package org.moflo.gl

import kotlin.math.max
import kotlin.math.min
import android.graphics.Bitmap
import android.opengl.GLES20.*
import android.opengl.GLUtils
import android.opengl.Matrix
import android.util.Log
import org.moflo.core.Growth
import org.moflo.core.Accessory
import org.moflo.core.Look
import org.moflo.core.Mesh
import org.moflo.core.Part
import org.moflo.core.Pose
import org.moflo.core.Sheet
import org.moflo.core.Talent
import org.moflo.core.Topic
import java.nio.ByteBuffer
import java.nio.ByteOrder

private fun compile(vs: String, fs: String): Int {
    val p = glCreateProgram()
    for ((t, s) in listOf(GL_VERTEX_SHADER to vs, GL_FRAGMENT_SHADER to fs)) {
        val h = glCreateShader(t)
        glShaderSource(h, s); glCompileShader(h)
        val ok = IntArray(1); glGetShaderiv(h, GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) error("shader : " + glGetShaderInfoLog(h))
        glAttachShader(p, h); glDeleteShader(h)
    }
    // Mêmes places d'attributs dans tous les programmes.
    listOf("p", "n", "c", "u", "v").forEachIndexed { i, a -> glBindAttribLocation(p, i, a) }
    glLinkProgram(p)
    return p
}

fun texture(bmp: Bitmap, mip: Boolean = false): Int {
    val id = IntArray(1); glGenTextures(1, id, 0)
    glBindTexture(GL_TEXTURE_2D, id[0])
    // Une image de taille quelconque n'est permise en ES 2 que sans répétition ni réductions.
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, if (mip) GL_LINEAR_MIPMAP_LINEAR else GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
    GLUtils.texImage2D(GL_TEXTURE_2D, 0, bmp, 0)
    if (mip) glGenerateMipmap(GL_TEXTURE_2D)
    bmp.recycle()
    return id[0]
}

private fun buffer(data: FloatArray): Int {
    val id = IntArray(1); glGenBuffers(1, id, 0)
    glBindBuffer(GL_ARRAY_BUFFER, id[0])
    glBufferData(GL_ARRAY_BUFFER, data.size * 4, ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(data); position(0) }, GL_STATIC_DRAW)
    return id[0]
}


/**
 * Le dessin en OpenGL ES 2 : le plus petit commun dénominateur des vieux
 * téléphones. Un fond, des vignettes et des créatures dont chaque morceau a sa
 * matrice. À n'utiliser que sur le fil qui possède le contexte.
 */
class Gl(val detail: Int) {
    private class Program(val id: Int) {
        private val at = HashMap<String, Int>()
        fun u(n: String) = at.getOrPut(n) { glGetUniformLocation(id, n) }
    }

    private val vertex = """
        attribute vec3 p,n,c,u; attribute vec2 v;
        uniform mat4 M; uniform vec4 cam,glass; uniform float burst;
        varying vec3 N,C,U; varying vec2 W; varying float G;
        void main(){
          vec4 q=M*vec4(p+n*burst,1.); N=(M*vec4(n,0.)).xyz; C=c; U=u; W=v;
          // La vitre (centre, plan, grossissement) : ce qui la dépasse s'y aplatit et s'y étale.
          G=glass.w*(q.z-glass.z); float o=max(0.,G); q.xy+=(q.xy-glass.xy)*o; q.z-=step(.0001,glass.w)*max(0.,q.z-glass.z);
          gl_Position=vec4(q.xy*cam.zw+cam.xy,-q.z*.12,1.);
        }"""
    private val precision = """
        #ifdef GL_FRAGMENT_PRECISION_HIGH
        precision highp float;
        #else
        precision mediump float;
        #endif
        """
    private val shade = """
        vec3 lit(vec3 c){
          vec3 n=normalize(N); if(n.z<0.) n=-n;
          float d=dot(n,vec3(-.421,.748,.514));
          return c*mix(vec3(.62,.58,.74),vec3(1.06),smoothstep(-.55,.75,d))*light;
        }"""
    private val varyings = "varying vec3 N,C,U; varying vec2 W; varying float G; uniform vec3 light; uniform float alpha;"

    private val plain = Program(compile(vertex, "$precision$varyings$shade void main(){ gl_FragColor=vec4(lit(C),1.)*alpha; }"))
    private val body = Program(
        compile(
            vertex,
            """$precision$varyings$shade uniform sampler2D skin;
            float inside(vec2 a){ vec2 b=step(vec2(.01),a)*step(a,vec2(.99)); return b.x*b.y; }
            void main(){
              vec4 a=texture2D(skin,vec2(clamp(U.x,.0,1.)*.5,U.y))*inside(U.xy)*step(.5,U.z);
              vec4 b=texture2D(skin,vec2(.5+clamp(W.x,.0,1.)*.5,W.y))*inside(W);
              vec3 c=C*(1.-b.a)+b.rgb; c=c*(1.-a.a)+a.rgb;
              gl_FragColor=vec4(lit(c),1.)*alpha;
            }""",
        ),
    )
    private val head = Program(
        compile(
            vertex,
            """$precision$varyings$shade uniform sampler2D face,iris;
            uniform vec4 eye; uniform vec4 gaze; uniform vec3 lidColor,ink;
            void main(){
              float on=step(-.5,U.z);
              vec4 a=texture2D(face,U.xy)*on;
              vec3 c=C*(1.-a.a)+a.rgb;
              vec2 e=vec2(abs(U.x-.5)-eye.x,U.y-eye.y)/eye.zw;
              float r=dot(e,e);
              vec4 i=texture2D(iris,U.xy-gaze.xy)*on*gaze.w*(1.-smoothstep(.86,.98,r));
              c=c*(1.-i.a)+i.rgb;
              float edge=-1.12+2.24*gaze.z;
              float lid=on*gaze.w*step(.02,gaze.z)*(1.-smoothstep(1.06,1.2,r));
              c=mix(c,lidColor,lid*(1.-smoothstep(edge-.04,edge+.04,e.y)));
              c=mix(c,ink,lid*(1.-smoothstep(.07,.13,abs(e.y-edge))));
              float on2=smoothstep(.0,.015,G); float rim=on2*(1.-smoothstep(.015,.07,G));
              gl_FragColor=vec4(mix(lit(c),(c*1.05+.06)*light,on2*.85)*(1.-.24*rim),1.)*alpha;
            }""",
        ),
    )
    private val flat = Program(
        compile(
            "attribute vec3 p; uniform vec4 box,uv; uniform vec2 turn; varying vec2 T; void main(){ T=uv.xy+vec2(p.x,p.y)*uv.zw; vec2 q=(p.xy-.5); q=vec2(q.x*turn.x-q.y*turn.y,q.x*turn.y+q.y*turn.x); gl_Position=vec4(box.xy+q*box.zw,0.,1.); }",
            "$precision varying vec2 T; uniform sampler2D t; uniform float alpha; void main(){ gl_FragColor=texture2D(t,T)*alpha; }",
        ),
    )
    private val shadow = Program(
        compile(
            "attribute vec3 p; uniform vec4 box; varying vec2 T; void main(){ T=p.xy*2.-1.; gl_Position=vec4(box.xy+(p.xy-.5)*box.zw,0.,1.); }",
            "$precision varying vec2 T; uniform float alpha; void main(){ float d=1.-smoothstep(.1,1.,length(T)); gl_FragColor=vec4(.10,.06,.24,1.)*d*alpha; }",
        ),
    )
    private val many by lazy { Program(compile("attribute vec2 p,v; attribute vec4 c; varying vec2 T; varying vec4 K; void main(){ T=v; K=c; gl_Position=vec4(p,0.,1.); }", "$precision varying vec2 T; varying vec4 K; uniform sampler2D t; void main(){ gl_FragColor=texture2D(t,T)*K; }")) }
    private val quad = buffer(floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 1f, 1f, 0f))
    private val sprites = texture(Decor.sprites(if (detail > 512) 1024 else 512), mip = true)
    private var background = 0

    private var w = 1
    private var h = 1
    private val m = FloatArray(16)
    private val base = FloatArray(16)
    private val part = FloatArray(16)
    private val tmp = FloatArray(16)

    init {
        glDisable(GL_CULL_FACE); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA); glDepthFunc(GL_LEQUAL)
        glGetError().let { if (it != 0) Log.w("moflo", "gl $it") }
    }

    fun size(w: Int, h: Int) { this.w = w; this.h = h; glViewport(0, 0, w, h) }

    fun background(bmp: Bitmap) { if (background != 0) glDeleteTextures(1, intArrayOf(background), 0); background = texture(bmp) }

    private fun flatPass(p: Program) {
        glUseProgram(p.id); glDisable(GL_DEPTH_TEST); glEnable(GL_BLEND)
        glBindBuffer(GL_ARRAY_BUFFER, quad)
        for (i in 1..4) glDisableVertexAttribArray(i)
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, 0, 0)
        glActiveTexture(GL_TEXTURE0)
    }

    private fun px(x: Float) = x / w * 2 - 1
    private fun py(y: Float) = 1 - y / h * 2

    fun begin() {
        // Sans fond (portraits) : transparent.
        if (background == 0) glClearColor(0f, 0f, 0f, 0f) else glClearColor(.13f, .16f, .36f, 1f)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        if (background == 0) return
        flatPass(flat)
        glDisable(GL_BLEND)
        glBindTexture(GL_TEXTURE_2D, background)
        glUniform4f(flat.u("box"), 0f, 0f, 2f, 2f); glUniform4f(flat.u("uv"), 0f, 1f, 1f, -1f); glUniform2f(flat.u("turn"), 1f, 0f); glUniform1f(flat.u("alpha"), 1f)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    /** Une vignette centrée en (x, y), en pixels. */
    fun sprite(cell: Int, x: Float, y: Float, size: Float, alpha: Float = 1f, turn: Float = 0f, flip: Boolean = false) {
        // Le jardin et ses gâteaux ont la leur aussi.
        if (cell >= Flora.CELLS) { if (flora == 0) flora = texture(Flora.sheet(if (detail > 512) 1024 else 512), mip = true); cell(flora, Flora.GRID, cell - Flora.CELLS, x, y, size, alpha, turn, flip) }
        // Les histoires et les visiteurs ont leur propre planche, peinte seulement si l'un d'eux se montre.
        else if (cell >= Decor.TALES) { if (tales == 0) tales = texture(Decor.tales(if (detail > 512) 1024 else 512), mip = true); cell(tales, Decor.TALE_GRID, cell - Decor.TALES, x, y, size, alpha, turn, flip) }
        else cell(sprites, Decor.GRID, cell, x, y, size, alpha, turn, flip)
    }

    private var tales = 0
    private var flora = 0

    private fun cell(from: Int, grid: Int, cell: Int, x: Float, y: Float, size: Float, alpha: Float, turn: Float, flip: Boolean) {
        flatPass(flat)
        glBindTexture(GL_TEXTURE_2D, from)
        val s = 1f / grid
        // Les vignettes ne tournent que de petits angles : le rapport largeur-hauteur suffit.
        glUniform4f(flat.u("box"), px(x), py(y), size / w * 2, size / h * 2)
        glUniform4f(flat.u("uv"), (cell % grid + if (flip) 1 else 0) * s, (cell / grid + 1) * s, if (flip) -s else s, -s)
        glUniform2f(flat.u("turn"), kotlin.math.cos(turn), kotlin.math.sin(turn)); glUniform1f(flat.u("alpha"), alpha)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    fun shadow(x: Float, y: Float, wide: Float, alpha: Float) {
        flatPass(shadow)
        glUniform4f(shadow.u("box"), px(x), py(y), wide / w * 2, wide * .3f / h * 2); glUniform1f(shadow.u("alpha"), alpha)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun solidPass(p: Program, vbo: Int) {
        glUseProgram(p.id)
        glBindBuffer(GL_ARRAY_BUFFER, vbo)
        var at = 0
        for ((i, n) in intArrayOf(3, 3, 3, 3, 2).withIndex()) { glEnableVertexAttribArray(i); glVertexAttribPointer(i, n, GL_FLOAT, false, Mesh.STRIDE * 4, at * 4); at += n }
    }

    private fun camera(p: Program, x: Float, y: Float, unit: Float, night: Float) {
        glUniform4f(p.u("cam"), px(x), py(y), unit / w * 2, unit / h * 2)
        glUniform1f(p.u("alpha"), 1f); glUniform1f(p.u("burst"), 0f); glUniform4f(p.u("glass"), 0f, 0f, 0f, 0f)
        glUniform3f(p.u("light"), 1 - .3f * night, 1 - .26f * night, 1 - .08f * night)
    }

    /**
     * Beaucoup de vignettes teintées en un seul appel : une grille entière et
     * ses étincelles ne coûtent presque rien, même à un vieux téléphone.
     */
    inner class Batch(sheet: Bitmap, private val grid: Int, private val most: Int) {
        private val from = texture(sheet, mip = true)
        private val data = FloatArray(most * 6 * WIDE)
        private val room = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        private val vbo = IntArray(1).also { glGenBuffers(1, it, 0) }[0]
        private var n = 0

        /** Centre et taille en pixels. [glow] de 0 (peinture) à 1 (lumière qui s'ajoute). [plain] : une couleur unie aux bords nets, prise au milieu de la vignette. */
        fun put(cell: Int, x: Float, y: Float, wide: Float, high: Float = wide, alpha: Float = 1f, turn: Float = 0f, rgb: Int = 0xFFFFFF, glow: Float = 0f, plain: Boolean = false) {
            if (n >= most || alpha <= 0f) return
            val c = if (turn == 0f) 1f else kotlin.math.cos(turn); val s = if (turn == 0f) 0f else kotlin.math.sin(turn)
            val r = (rgb shr 16 and 255) / 255f * alpha; val g = (rgb shr 8 and 255) / 255f * alpha; val b = (rgb and 255) / 255f * alpha; val a = alpha * (1 - glow)
            val u = (cell % grid).toFloat() / grid; val v = (cell / grid).toFloat() / grid; val d = 1f / grid
            var o = n++ * 6 * WIDE
            for (k in CORNERS) {
                val i = k and 1; val j = k shr 1
                val px = (i - .5f) * wide; val py = (j - .5f) * high
                data[o++] = (x + px * c - py * s) / w * 2 - 1; data[o++] = 1 - (y + px * s + py * c) / h * 2
                data[o++] = r; data[o++] = g; data[o++] = b; data[o++] = a
                data[o++] = u + (if (plain) .5f else i.toFloat()) * d; data[o++] = v + (if (plain) .5f else j.toFloat()) * d
            }
        }

        fun draw() {
            if (n == 0) return
            glUseProgram(many.id); glDisable(GL_DEPTH_TEST); glEnable(GL_BLEND)
            glBindBuffer(GL_ARRAY_BUFFER, vbo)
            room.clear(); room.put(data, 0, n * 6 * WIDE); room.position(0)
            glBufferData(GL_ARRAY_BUFFER, n * 6 * WIDE * 4, room, GL_STREAM_DRAW)
            glDisableVertexAttribArray(1); glDisableVertexAttribArray(3)
            for ((i, size, at) in PARTS) { glEnableVertexAttribArray(i); glVertexAttribPointer(i, size, GL_FLOAT, false, WIDE * 4, at * 4) }
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, from)
            glDrawArrays(GL_TRIANGLES, 0, n * 6)
            n = 0
        }
    }

    /** Un solide simple : balle, œuf. */
    inner class Solid(data: FloatArray) {
        private val vbo = buffer(data)
        private val count = data.size / Mesh.STRIDE

        fun draw(x: Float, y: Float, unit: Float, night: Float = 0f, roll: Float = 0f, yaw: Float = 0f, squash: Float = 1f, burst: Float = 0f, alpha: Float = 1f, pitch: Float = 0f) {
            solidPass(plain, vbo)
            glEnable(GL_DEPTH_TEST); if (alpha < 1) glEnable(GL_BLEND) else glDisable(GL_BLEND)
            glClear(GL_DEPTH_BUFFER_BIT)
            Matrix.setIdentityM(m, 0); if (pitch != 0f) Matrix.rotateM(m, 0, pitch, 1f, 0f, 0f); Matrix.rotateM(m, 0, roll, 0f, 0f, 1f); Matrix.scaleM(m, 0, 1 / squash, squash, 1f); Matrix.rotateM(m, 0, yaw, 0f, 1f, 0f)
            camera(plain, x, y, unit, night)
            glUniformMatrix4fv(plain.u("M"), 1, false, m, 0); glUniform1f(plain.u("burst"), burst); glUniform1f(plain.u("alpha"), alpha)
            glDrawArrays(GL_TRIANGLES, 0, count)
        }

        fun free() = glDeleteBuffers(1, intArrayOf(vbo), 0)
    }

    /** Une créature prête à dessiner. À refaire quand elle grandit ou s'habille. */
    inner class Body(val sheet: Sheet, val growth: Growth, worn: Set<Accessory>, emblem: Topic?, bloom: Int = 0, calling: Talent? = null) {
        private val mesh = Mesh.of(sheet, growth, worn)
        private val vbo = buffer(mesh.vertices)
        private val paint = Painter(sheet, growth, emblem, bloom, calling)
        private val faces = arrayOfNulls<Int>(Look.entries.size)
        private val iris = texture(paint.iris(detail), mip = true)
        private val skin = texture(paint.skin(detail / 2), mip = true)
        val height = mesh.headTop * growth.size.toFloat()
        /** Le point le plus haut, oreilles et bonnet compris : les bulles se posent au-dessus. */
        val crown = listOf(Part.HEAD, Part.EAR_LEFT, Part.EAR_RIGHT).maxOf { p -> mesh.ranges.getValue(p).maxOfOrNull { mesh.vertices[it * Mesh.STRIDE + 1] } ?: 0f }.coerceIn(mesh.headTop, mesh.headTop * 1.4f) * growth.size.toFloat()

        /** La tête, sans oreilles : demi-largeur, milieu, et où passe la vitre. */
        private val skull = mesh.ranges.getValue(Part.HEAD).let { r -> FloatArray(6).also { b ->
            b.fill(Float.MAX_VALUE, 0, 3); b.fill(-Float.MAX_VALUE, 3, 6)
            for (i in r) for (k in 0..2) { val v = mesh.vertices[i * Mesh.STRIDE + k]; b[k] = min(b[k], v); b[k + 3] = max(b[k + 3], v) }
        } }
        val cheek = max(-skull[0], skull[3]) * growth.size.toFloat()
        val chin = (skull[1] * .56f + skull[4] * .44f) * growth.size.toFloat()

        // Un visage n'est peint que la première fois qu'il sert.
        private fun face(l: Look) = faces[l.ordinal] ?: texture(paint.face(detail, l), mip = true).also { faces[l.ordinal] = it }

        fun free() {
            glDeleteBuffers(1, intArrayOf(vbo), 0)
            val t = (faces.filterNotNull() + iris + skin).toIntArray(); glDeleteTextures(t.size, t, 0)
        }

        private fun deg(v: Double) = Math.toDegrees(v).toFloat()
        private fun FloatArray.around(p: FloatArray, turn: () -> Unit) { Matrix.translateM(this, 0, p[0], p[1], p[2]); turn(); Matrix.translateM(this, 0, -p[0], -p[1], -p[2]) }

        fun draw(p: Pose, x: Float, ground: Float, unit: Float, night: Float) {
            val s = growth.size.toFloat()
            glEnable(GL_DEPTH_TEST); glDisable(GL_BLEND); glClear(GL_DEPTH_BUFFER_BIT)
            glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, iris)
            val q = p.squash.toFloat(); val spread = 1 / kotlin.math.sqrt(q)
            Matrix.setIdentityM(base, 0)
            Matrix.rotateM(base, 0, 7.4f, 1f, 0f, 0f)
            Matrix.translateM(base, 0, 0f, p.lift.toFloat(), 0f)
            // Le roulis tourne autour du milieu du corps ; un petit penché, autour des pieds.
            val mid = height * .5f * (1 - kotlin.math.cos(p.roll).toFloat()) / 2
            Matrix.translateM(base, 0, 0f, mid, 0f); Matrix.rotateM(base, 0, deg(p.roll), 0f, 0f, 1f); Matrix.translateM(base, 0, 0f, -mid, 0f)
            Matrix.scaleM(base, 0, s * spread, s * q, s * spread)
            Matrix.rotateM(base, 0, deg(p.yaw), 0f, 1f, 0f)

            fun send(prog: Program, r: IntRange) { glUniformMatrix4fv(prog.u("M"), 1, false, part, 0); glDrawArrays(GL_TRIANGLES, r.first, r.last - r.first + 1) }
            fun copy(from: FloatArray) = System.arraycopy(from, 0, part, 0, 16)
            val breath = p.breath.toFloat()

            solidPass(plain, vbo); camera(plain, x, ground, unit, night)
            for ((i, leg) in LEGS.withIndex()) {
                copy(base); part.around(mesh.pivots.getValue(leg)) { Matrix.rotateM(part, 0, deg(p.legs[i]), 1f, 0f, 0f) }
                send(plain, mesh.ranges.getValue(leg))
            }
            copy(base); part.around(mesh.pivots.getValue(Part.TAIL)) { Matrix.rotateM(part, 0, deg(p.tail), 0f, .5f, 1f) }
            send(plain, mesh.ranges.getValue(Part.TAIL))
            // La tête porte les oreilles.
            System.arraycopy(base, 0, tmp, 0, 16)
            val neck = mesh.pivots.getValue(Part.HEAD)
            Matrix.translateM(tmp, 0, 0f, breath * 1.2f, 0f)
            tmp.around(neck) { Matrix.rotateM(tmp, 0, deg(p.headYaw), 0f, 1f, 0f); Matrix.rotateM(tmp, 0, deg(p.headPitch), 1f, 0f, 0f); Matrix.rotateM(tmp, 0, deg(p.headRoll), 0f, 0f, 1f) }
            for ((ear, a) in arrayOf(Part.EAR_LEFT to -p.earLeft, Part.EAR_RIGHT to p.earRight)) {
                copy(tmp); part.around(mesh.pivots.getValue(ear)) { Matrix.rotateM(part, 0, deg(a), 0f, 0f, 1f) }
                send(plain, mesh.ranges.getValue(ear))
            }

            solidPass(body, vbo); camera(body, x, ground, unit, night)
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, skin); glUniform1i(body.u("skin"), 0)
            copy(base); Matrix.scaleM(part, 0, 1 + breath, 1 + breath, 1 + breath)
            send(body, mesh.ranges.getValue(Part.BODY)); mesh.scarf?.let { send(body, it) }

            solidPass(head, vbo); camera(head, x, ground, unit, night)
            if (p.press > .01) {
                // La vitre coupe le devant de la tête : plus il pousse, plus la trace est large.
                val deep = (skull[5] - skull[2]) / 2 * s; val at = floatArrayOf(0f, (skull[1] * .6f + skull[4] * .4f), skull[5], 1f); val to = FloatArray(4)
                Matrix.multiplyMV(to, 0, tmp, 0, at, 0)
                glUniform4f(head.u("glass"), to[0], to[1], to[2] - deep * .36f * p.press.toFloat(), .95f / deep)
            }
            glBindTexture(GL_TEXTURE_2D, face(p.look)); glUniform1i(head.u("face"), 0); glUniform1i(head.u("iris"), 1)
            val f = paint.face
            val open = p.look == Look.NEUTRAL || p.look == Look.CURIOUS || p.look == Look.SULKY
            glUniform4f(head.u("eye"), (f.x / 2).toFloat(), (.5 - f.y / 2).toFloat(), (paint.eyeX(p.look) / 2).toFloat(), (paint.eyeY(p.look) / 2).toFloat())
            glUniform4f(head.u("gaze"), (p.gazeX * f.radius * .13).toFloat(), (-p.gazeY * f.radius * .13).toFloat(), p.lid.coerceIn(.0, 1.0).toFloat(), if (open && p.look != Look.SULKY) 1f else if (open) .999f else 0f)
            rgb(head.u("lidColor"), paint.lid); rgb(head.u("ink"), paint.stroke)
            copy(tmp); send(head, mesh.ranges.getValue(Part.HEAD))
        }

        private fun rgb(u: Int, c: Int) = glUniform3f(u, (c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f)
    }

    private companion object {
        val LEGS = arrayOf(Part.LEG_FL, Part.LEG_FR, Part.LEG_BL, Part.LEG_BR)
        /** Place, couleur, vignette : huit nombres par sommet. */
        const val WIDE = 8
        val CORNERS = intArrayOf(0, 1, 2, 2, 1, 3)
        val PARTS = listOf(Triple(0, 2, 0), Triple(2, 4, 2), Triple(4, 2, 6))
    }
}
