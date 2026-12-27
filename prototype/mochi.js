// Générateur de Mochis : graine -> fiche de traits -> maillage + dessins à plat.
// Aucune dépendance. fiche() et maillage() n'utilisent pas le navigateur.
const Mochi = (() => {
  // ---------- Hasard reproductible ----------
  function hache(texte) {
    let h = 2166136261;
    for (let i = 0; i < texte.length; i++) h = Math.imul(h ^ texte.charCodeAt(i), 16777619);
    h ^= h >>> 16; h = Math.imul(h, 2246822507); h ^= h >>> 13; h = Math.imul(h, 3266489909);
    return (h ^ (h >>> 16)) >>> 0;
  }
  function tirage(n) { // mulberry32
    return () => {
      n = (n + 0x6d2b79f5) | 0;
      let t = Math.imul(n ^ (n >>> 15), 1 | n);
      t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
  }

  // ---------- Catalogue ----------
  // t : rayons de la tête, c : rayons du corps, k : 2 = rond, 4 = carré,
  // e : évasement vers le bas, p : pointe au sommet, d : distance tête-corps
  const CORPS = {
    'boule':     { t: [.86, .78, .76], c: [.70, .55, .70], k: 2.1, e: .04, p: 0,   d: .62 },
    'galet':     { t: [1.05, .62, .80], c: [.80, .44, .74], k: 2.3, e: .05, p: 0,  d: .62 },
    'poire':     { t: [.70, .70, .66], c: [.88, .64, .80], k: 2,   e: .16, p: 0,   d: .60 },
    'goutte':    { t: [.84, .80, .74], c: [.68, .52, .68], k: 2,   e: .22, p: .34, d: .60 },
    'haricot':   { t: [.68, .86, .66], c: [.62, .62, .64], k: 2.3, e: .02, p: 0,   d: .66 },
    'daifuku':   { t: [1.0, .70, .84], c: [.98, .42, .84], k: 2.4, e: .16, p: 0,   d: .40 },
    'caramel':   { t: [.82, .72, .72], c: [.66, .52, .68], k: 4.2, e: .02, p: 0,   d: .68 },
    'champignon':{ t: [1.02, .66, .86], c: [.54, .56, .58], k: 2.2, e: .20, p: .06, d: .70 },
  };
  const OREILLES = ['feuilles', 'tombantes', 'chat', 'rondes', 'lapin', 'cornes', 'antennes', 'nageoires', 'axolotl', 'demi-lunes', 'plumes', 'boutons'];
  const QUEUES = ['feuille', 'double feuille', 'pompon', 'spirale', 'panache', 'perle', 'nageoire', 'boule', 'étoile', 'fleur', 'goutte', 'annelée'];
  const YEUX = ['perles', 'ovales', 'losanges', 'étoiles', 'fente', 'anneaux', 'cœurs', 'points', 'reflets', 'bicolores'];
  const BOUCHES = ['sourire', 'chat', 'croc', 'coin'];
  const MOTIFS = ['uni', 'étoile', 'lune', 'cœur', 'rayures', 'vague', 'pois', 'goutte', 'fleur', 'nuage', 'triangles', 'anneau', 'losanges', 'feuille', 'taches'];
  // Palettes choisies à la main : corps, ventre, accent, trait
  const PALETTES = {
    'menthe corail': ['#97d5a2', '#f8e3c1', '#fa7a66', '#6b2b2b'],
    'nuit citron':   ['#4a5296', '#f8e3c1', '#ffd34a', '#23264f'],
    'lilas':         ['#bda4e6', '#f6ecff', '#ff8fb8', '#4a2f75'],
    'cacao vanille': ['#96674f', '#fbe6c0', '#ff9fae', '#3f231a'],
    'pêche':         ['#ffb48f', '#fff0dc', '#e8576b', '#6d2c2f'],
    'ciel':          ['#8ecdf2', '#fdf5e3', '#ffb03b', '#234a70'],
    'fraise':        ['#ff8c9d', '#fff0ea', '#b93360', '#6a1836'],
    'citron vert':   ['#cfe07a', '#fffbe0', '#3f9c6d', '#3c4a1c'],
    'lavande nuit':  ['#6a558f', '#eadcf5', '#8fe3cf', '#2c2047'],
    'sable lagon':   ['#ecd2a0', '#fff8e6', '#2fa9ad', '#5b4221'],
    'brume':         ['#b9c3cf', '#fbfbf7', '#f47c6a', '#36414f'],
    'mandarine':     ['#ff9d4d', '#ffeccb', '#3e7cc0', '#66300d'],
    'lagon':         ['#4fbdb6', '#e9fbf0', '#ff8a7a', '#124a4e'],
    'myrtille':      ['#586fc9', '#e6ebff', '#ff9fc8', '#212c66'],
    'crème rosée':   ['#fae3d3', '#fffaf4', '#f08aa0', '#74414a'],
    'réglisse':      ['#54505f', '#d9d3e2', '#ff7f8f', '#1f1c28'],
    'moutarde':      ['#e5b53f', '#fff2c7', '#7c4d9e', '#573d0b'],
    'forêt':         ['#4f8d6b', '#ecf1cf', '#ffc05c', '#17402c'],
    'dragée':        ['#ffbcd9', '#fff6fb', '#6fb7e8', '#7a2f58'],
    'brique':        ['#c7624f', '#fde0c6', '#ffd069', '#4c1a15'],
  };
  const CARACTERES = {
    'taquin':   { humeur: 'neutre',  joue: 'Oui, mais j’ai inventé une règle. Elle m’avantage beaucoup.' },
    'rêveur':   { humeur: 'endormi', joue: 'On joue à trouver des formes dans le plafond ?' },
    'gourmand': { humeur: 'content', joue: 'D’accord. Le gagnant choisit le goûter. Le perdant aussi.' },
    'timide':   { humeur: 'neutre',  joue: 'Oui… mais on ne compte pas les points, hein ?' },
    'curieux':  { humeur: 'curieux', joue: 'À quoi ? Et si on mélangeait deux jeux ?' },
    'grognon':  { humeur: 'boudeur', joue: 'Bon. Une partie. Peut-être trois.' },
  };
  const EXPRESSIONS = ['neutre', 'content', 'endormi', 'curieux', 'boudeur'];
  const ACCESSOIRES = ['bonnet', 'lunettes', 'foulard'];
  const VERSION = 1;

  // ---------- Graine -> fiche ----------
  // Chaque trait a son propre tirage : en ajouter un ne décale pas les autres.
  function fiche(graine) {
    graine = String(graine);
    const de = nom => tirage(hache(graine + '/' + nom));
    const choix = (nom, liste) => liste[Math.floor(de(nom)() * liste.length)];
    const entre = (r, a, b) => +(a + (b - a) * r()).toFixed(3);
    const f = {
      version: VERSION, graine,
      nom: nomme(de('nom')),
      caractere: choix('caractere', Object.keys(CARACTERES)),
      dominant: choix('dominant', ['oreilles', 'queue', 'yeux', 'motif']),
      corps: choix('corps', Object.keys(CORPS)),
      oreilles: choix('oreilles', OREILLES),
      queue: choix('queue', QUEUES),
      yeux: choix('yeux', YEUX),
      bouche: choix('bouche', BOUCHES),
      motif: choix('motif', MOTIFS),
      palette: choix('palette', Object.keys(PALETTES)),
      facettes: hache(graine + '/facettes'),
    };
    // Un motif dominant ne peut pas être absent.
    if (f.dominant === 'motif' && f.motif === 'uni') f.motif = 'étoile';
    const r = de('mesures'), fort = t => (f.dominant === t ? 1.32 : .92);
    f.mesures = {
      largeur: entre(r, .92, 1.1), hauteur: entre(r, .92, 1.1), corpulence: entre(r, .9, 1.12),
      oreilles: +(entre(r, .88, 1.12) * fort('oreilles')).toFixed(3), angle: entre(r, -.16, .22),
      queue: +(entre(r, .88, 1.12) * fort('queue')).toFixed(3),
      yeux: +(entre(r, .9, 1.1) * (f.dominant === 'yeux' ? 1.22 : .95)).toFixed(3),
      ecart: entre(r, .4, .52), regard: entre(r, -.12, .06),
      motif: +(entre(r, .9, 1.1) * fort('motif')).toFixed(3),
    };
    return f;
  }
  function nomme(r) {
    const a = ['Mo', 'Pi', 'Lu', 'Ko', 'Na', 'Bi', 'Yu', 'To', 'Mi', 'Ba', 'Ni', 'Fu', 'Pa', 'Chi', 'Do', 'Zu', 'Ma', 'Ri'];
    const b = ['chi', 'mo', 'lo', 'ka', 'pou', 'na', 'ri', 'bo', 'mi', 'to', 'nou', 'ko', 'li', 'zu', 'ya', 'pi'];
    const p = l => l[Math.floor(r() * l.length)];
    const n = p(a) + p(b) + (r() < .3 ? p(b) : '');
    return /^pi(ka|chu)/i.test(n) ? nomme(r) : n; // noms déjà pris ailleurs
  }
  const graineNeuve = () => {
    const o = crypto.getRandomValues(new Uint8Array(10)), s = 'abcdefghjkmnpqrstuvwxyz23456789';
    return Array.from(o, x => s[x % s.length]).join('');
  };
  const combinaisons = () => [Object.keys(CORPS), OREILLES, QUEUES, YEUX, BOUCHES, MOTIFS, Object.keys(PALETTES)].reduce((n, l) => n * l.length, 1);

  // ---------- Vecteurs ----------
  const add = (a, b, s = 1) => [a[0] + b[0] * s, a[1] + b[1] * s, a[2] + b[2] * s];
  const mul = (a, s) => [a[0] * s, a[1] * s, a[2] * s];
  const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
  const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
  const norm = a => mul(a, 1 / (Math.hypot(...a) || 1));
  const rvb = h => [1, 3, 5].map(i => parseInt(h.slice(i, i + 2), 16) / 255);
  const mix = (a, b, t) => a.map((v, i) => v + (b[i] - v) * t);
  const clair = h => dot(rvb(h), [.3, .59, .11]);

  // Sphère géodésique, sommets partagés pour que les irrégularités se raccordent.
  const sph = {};
  function sphere(n) {
    if (sph[n]) return sph[n];
    const g = (1 + Math.sqrt(5)) / 2, s = [], cle = new Map(), tri = [];
    const B = [[-1, g, 0], [1, g, 0], [-1, -g, 0], [1, -g, 0], [0, -1, g], [0, 1, g], [0, -1, -g], [0, 1, -g], [g, 0, -1], [g, 0, 1], [-g, 0, -1], [-g, 0, 1]];
    const F = [[0, 11, 5], [0, 5, 1], [0, 1, 7], [0, 7, 10], [0, 10, 11], [1, 5, 9], [5, 11, 4], [11, 10, 2], [10, 7, 6], [7, 1, 8], [3, 9, 4], [3, 4, 2], [3, 2, 6], [3, 6, 8], [3, 8, 9], [4, 9, 5], [2, 4, 11], [6, 2, 10], [8, 6, 7], [9, 8, 1]];
    const id = p => {
      p = norm(p); const k = p.map(v => Math.round(v * 1e4)).join();
      if (!cle.has(k)) { cle.set(k, s.length); s.push(p); }
      return cle.get(k);
    };
    for (const [a, b, c] of F) {
      const P = (i, j) => id(add(add(mul(B[a], n - i - j), B[b], i), B[c], j));
      for (let i = 0; i < n; i++) for (let j = 0; j < n - i; j++) {
        tri.push([P(i, j), P(i + 1, j), P(i, j + 1)]);
        if (i + j < n - 1) tri.push([P(i + 1, j), P(i + 1, j + 1), P(i, j + 1)]);
      }
    }
    return (sph[n] = { s, tri });
  }

  // ---------- Fiche -> maillage ----------
  // Sommet = position 3, normale 3, couleur 3, dessin de face 3, dessin de flanc 2
  const PAS = 14, VUE = norm([.48, .1, .88]);
  function maillage(f, porte = []) {
    const o = [], m = f.mesures, B = CORPS[f.corps], alea = tirage(f.facettes);
    const [cp, cv, ca] = PALETTES[f.palette].map(rvb), ombre = mix(cp, [.12, .06, .25], .2);
    const T = [B.t[0] * m.largeur, B.t[1] * m.hauteur, B.t[2]], C = [B.c[0] * m.corpulence, B.c[1], B.c[2] * m.corpulence];
    const yc = C[1] + .13, yt = yc + C[1] * B.d + T[1] * .62, ct = [0, yt, .1], cc = [0, yc, -.06];

    function tri(a, b, c, col, u, v) {
      const n = norm(cross(add(b, a, -1), add(c, a, -1)));
      [a, b, c].forEach((p, i) => o.push(...p, ...n, ...col, ...(u ? u[i] : [0, 0, -1]), ...(v ? v[i] : [-9, -9])));
    }
    // Déformation commune à la tête, au corps et au bonnet
    function forme(d, R, c, e, p, k) {
      const q = Math.pow(Math.abs(d[0]) ** k + Math.abs(d[1]) ** k + Math.abs(d[2]) ** k, 1 / k);
      let [x, y, z] = mul(d, 1 / q); const s = 1 - e * y;
      if (y > 0) { const r = 1 - p * .55 * y; x *= r; z *= r; y += p * y ** 4; }
      return [c[0] + x * s * R[0], c[1] + y * R[1], c[2] + z * s * R[2]];
    }
    const tete = d => forme(norm(d), T, ct, B.e, B.p, B.k);
    const solides = [];
    function masse(R, c, e, p, k, region) {
      const S = sphere(3), P = S.s.map(d => forme(d, R.map(v => v * (1 + (alea() - .5) * .07)), c, e, p, k));
      for (const t of S.tri) {
        const q = t.map(i => P[i]); solides.push(q);
        const g = mul(add(add(q[0], q[1]), q[2]), 1 / 3), d = norm(add(g, c, -1));
        const u = d[2] > .08 && q.map(p => [.5 + (p[0] - c[0]) / 2, .5 - (p[1] - c[1]) / 2, region]);
        const v = region && Math.abs(d[0]) > .22 && d[2] < .85 && q.map(p => [.5 - (p[2] - c[2] - .06) / 1.5, .5 - (p[1] - c[1] - .06) / 1.5]);
        tri(...q, cp, u, v);
      }
    }
    function bille(c, R, col, n = 2) {
      const S = sphere(n), P = S.s.map(d => { const p = [c[0] + d[0] * R[0], c[1] + d[1] * R[1], c[2] + d[2] * R[2]]; return p; });
      for (const t of S.tri) tri(...t.map(i => P[i]), col);
    }
    // Tube à section elliptique : sert aux cornes, feuilles, tiges, écharpes
    function tube(ch, larg, ep, col, F = VUE, n = 6) {
      const L = ch.length, R = ch.map((p, i) => {
        const t = norm(add(ch[Math.min(i + 1, L - 1)], ch[Math.max(i - 1, 0)], -1));
        let a = add(F, t, -dot(F, t)); if (Math.hypot(...a) < .05) a = cross(t, [1, .2, 0]);
        a = norm(a); const w = cross(t, a);
        return Array.from({ length: n }, (_, j) => { const x = j / n * Math.PI * 2; return add(add(p, w, Math.cos(x) * larg[i]), a, Math.sin(x) * ep[i]); });
      });
      const c = i => (typeof col === 'function' ? col(i) : col);
      for (let i = 0; i < L - 1; i++) for (let j = 0; j < n; j++) {
        const k = (j + 1) % n;
        if (larg[i] > 0) tri(R[i][j], R[i][k], R[i + 1][j], c(i));
        if (larg[i + 1] > 0) tri(R[i][k], R[i + 1][k], R[i + 1][j], c(i));
      }
      for (const i of [0, L - 1]) if (larg[i] > 0) for (let j = 0; j < n; j++) tri(ch[i], R[i][j], R[i][(j + 1) % n], c(i ? i - 1 : 0));
    }
    const PROFIL = [.42, .92, 1, .66, 0];
    function feuille(p, dir, L, l, col, dedans, F = VUE, plie = [0, 0, 0]) {
      dir = norm(dir);
      const ch = (q, k) => PROFIL.map((_, i) => { const t = i / 4 * k; return add(add(q, dir, L * t), plie, t * t * L); });
      tube(ch(p, 1), PROFIL.map(v => v * l), PROFIL.map(v => v * l * .32), col, F);
      if (dedans) tube(ch(add(add(p, dir, L * .06), F, l * .17), .8), PROFIL.map(v => v * l * .6), PROFIL.map(v => v * l * .2), dedans, F);
    }
    const courbe = (n, fn) => Array.from({ length: n }, (_, i) => fn(i / (n - 1)));

    // Corps, tête, pattes
    masse(C, cc, .06, 0, 2.2, 1);
    masse(T, ct, B.e, B.p, B.k, 0);
    for (const x of [-1, 1]) for (const z of [-1, 1]) {
      const S = sphere(2), c = [x * C[0] * .54, .17, cc[2] + z * C[2] * .52];
      const P = S.s.map(d => [c[0] + d[0] * .2, Math.max(0, c[1] + d[1] * .23), c[2] + d[2] * .21]);
      for (const t of S.tri) tri(...t.map(i => P[i]), z > 0 ? cp : ombre);
    }

    // Oreilles : sur les côtés, sous la zone du bonnet
    const e = m.oreilles, AV = [0, .05, 1];
    for (const x of [-1, 1]) {
      const a = .2 + m.angle, base = (h = a, q = .9) => { const p = tete([Math.cos(h), Math.sin(h), 0]); return [x * p[0] * q, ct[1] + (p[1] - ct[1]) * q, ct[2] - .02]; };
      const d = (X, Y, Z = 0) => [x * X, Y + m.angle, Z];
      ({
        'feuilles': () => feuille(base(), d(1, .05), .62 * e, .2 * e, cp, cv, AV, [0, -.25, 0]),
        'tombantes': () => feuille(base(.42), d(1, .1), .86 * e, .22 * e, cp, ca, AV, [-x * .45, -1, 0]),
        'chat': () => feuille(base(.72), d(.62, 1), .5 * e, .27 * e, cp, ca, AV),
        'rondes': () => { const p = add(base(.62), d(.24 * e, .16 * e)); bille(p, [.3 * e, .3 * e, .12], cp); bille(add(p, [0, 0, .08]), [.19 * e, .19 * e, .08], cv); },
        'lapin': () => feuille(base(.78), d(.42, 1), 1.02 * e, .17 * e, cp, cv, AV, [x * .3, -.12, 0]),
        'cornes': () => tube(courbe(5, t => add(base(.62), [x * (.34 * t - .1 * t * t) * e, .46 * t * t * e + .1 * t, 0])), [.15, .125, .095, .055, 0], [.15, .125, .095, .055, 0], i => (i % 2 ? cv : ca), AV),
        'antennes': () => { const ch = courbe(5, t => add(base(.8), [x * .42 * t * e, (.62 * t - .2 * t * t) * e, .05 * t])); tube(ch, Array(5).fill(.045), Array(5).fill(.045), ombre, AV); bille(ch[4], [.14 * e, .14 * e, .14 * e], ca); },
        'nageoires': () => [.62, .12, -.38].forEach((h, i) => feuille(base(.18, .88), d(1, h), [.52, .62, .42][i] * e, .12 * e, i === 1 ? ca : cp, null, AV)),
        'axolotl': () => [.75, .2, -.3].forEach((h, i) => { const p = base(.15 + h * .4), q = add(p, d(.36 * e, h * .34 * e)); tube([p, q], [.07, .05], [.07, .05], cp, AV, 5); bille(q, [.12 * e, .12 * e, .1 * e], ca, 1); }),
        'demi-lunes': () => tube(courbe(7, t => { const w = -1.1 + 2.5 * t; return add(base(.3), [x * (Math.cos(w) * .36 - .06) * e, Math.sin(w) * .36 * e, 0]); }), [0, .08, .13, .15, .13, .08, 0].map(v => v * e), [0, .05, .07, .08, .07, .05, 0], ca, AV),
        'plumes': () => [[.9, .75, .7], [1, .15, .52]].forEach(([X, Y, L], i) => feuille(base(.4), d(X, Y), L * e, .13 * e, i ? ca : cp, i ? null : cv, AV, [0, -.2, 0])),
        'boutons': () => bille(add(base(.55), d(.06, .04)), [.2 * e, .2 * e, .17], ca, 1),
      })[f.oreilles]();
    }

    // Queue : part du dos, déportée pour rester visible de trois quarts
    const q = m.queue * 1.12, b = [C[0] * .42, yc + .06, cc[2] - C[2] * .72], D = norm([.78, .42, -.5]), H = [0, 1, 0], W = norm(cross(H, VUE));
    const tige = (L, r, col = cp) => { const ch = courbe(5, t => add(add(b, D, L * t), H, .28 * L * t * t)); tube(ch, Array(5).fill(r), Array(5).fill(r), col); return ch[4]; };
    ({
      'feuille': () => feuille(b, add(D, H, .35), .95 * q, .24 * q, cp, ca),
      'double feuille': () => { feuille(b, add(D, H, 1), .8 * q, .2 * q, ca, cv); feuille(b, add(D, H, -.1), .8 * q, .2 * q, ca, cv); },
      'pompon': () => bille(tige(.5 * q, .06), [.25 * q, .25 * q, .25 * q], ca),
      'spirale': () => { const n = 15, ch = courbe(n, t => { const w = t * 8.2 - 1.2, r = (.34 - .25 * t) * q; return add(add(add(b, D, .5 * q), W, -Math.cos(w) * r), H, .12 * q + Math.sin(w) * r); }); ch.unshift(b); const r = courbe(n + 1, t => .1 - .05 * t); tube(ch, r, r, i => (i > n - 5 ? ca : cp)); },
      'panache': () => { const ch = courbe(6, t => add(add(b, D, .8 * q * t), H, .62 * q * t * t)), r = [.1, .22, .29, .27, .16, 0].map(v => v * q); tube(ch, r, r, i => (i > 2 ? cv : cp)); },
      'perle': () => { const p = tige(.78 * q, .05); bille(p, [.13 * q, .13 * q, .13 * q], ca, 1); },
      'nageoire': () => { const p = tige(.34 * q, .11); feuille(add(p, D, -.06), add(D, H, 1.3), .56 * q, .17 * q, ca); feuille(add(p, D, -.06), add(D, H, -.9), .56 * q, .17 * q, ca); },
      'boule': () => bille(add(b, D, .14), [.24 * q, .24 * q, .24 * q], cv),
      'étoile': () => { const p = add(tige(.5 * q, .06), D, .12); for (let i = 0; i < 5; i++) { const w = i / 5 * Math.PI * 2 + 1.57; feuille(p, add(mul(W, -Math.cos(w)), H, Math.sin(w)), .32 * q, .12 * q, ca); } },
      'fleur': () => { const p = add(tige(.5 * q, .05), D, .1); for (let i = 0; i < 5; i++) { const w = i / 5 * Math.PI * 2 + 1.57; bille(add(add(p, W, -Math.cos(w) * .17 * q), H, Math.sin(w) * .17 * q), [.12 * q, .12 * q, .08 * q], ca, 1); } bille(add(p, VUE, .07), [.1 * q, .1 * q, .1 * q], cv, 1); },
      'goutte': () => { const p = tige(.32 * q, .07), r = [.08, .22, .24, .14, 0].map(v => v * q); tube(courbe(5, t => add(add(p, D, .5 * q * t - .05), H, .3 * q * t)), r, r, ca); },
      'annelée': () => { const r = courbe(8, t => (.15 - .06 * t) * q); r[7] = 0; tube(courbe(8, t => add(add(b, D, .85 * q * t), H, .5 * q * Math.sin(t * 2.4))), r, r, i => (i % 2 ? ca : cp)); },
    })[f.queue]();

    // Accessoires : posés sur la surface réellement obtenue
    const rayon = (y, w) => { // distance axe -> surface, dans la direction w
      const d = [Math.sin(w), 0, Math.cos(w)], O = [0, y, .02]; let R = 0;
      for (const s of solides) { const t = touche(O, d, s); if (t > R) R = t; }
      return R || .5;
    };
    if (porte.includes('bonnet')) {
      const S = sphere(4), S0 = .42, P = S.s.map(d => { const p = tete(d); return add(ct, add(p, ct, -1), 1.07); });
      for (const t of S.tri) if (t.every(i => S.s[i][1] > S0 - .12)) tri(...t.map(i => P[i]), ca);
      const ch = courbe(17, t => { const w = t * Math.PI * 2, r = Math.sqrt(1 - S0 * S0); return add(ct, add(tete([Math.sin(w) * r, S0, Math.cos(w) * r]), ct, -1), 1.06); });
      tube(ch, Array(17).fill(.1), Array(17).fill(.07), cv, H.map((v, i) => v + [0, 0, .001][i]), 6);
      bille(add(ct, [0, T[1] * (1.07 + B.p * 1.07) + .1, 0]), [.17, .17, .17], cv);
    }
    if (porte.includes('lunettes')) {
      const y = visage(f), r = y.r * 1.32, Z = (X, Y) => { let R = -9; for (const s of solides) R = Math.max(R, touche([X, Y, -3], [0, 0, 1], s) || -9); return R - 3 + .05; };
      const noir = [.2, .14, .2], z = Z(y.x, yt + y.y) + .05;
      for (const x of [-1, 1]) {
        tube(courbe(15, t => { const w = t * Math.PI * 2; return [x * y.x + Math.cos(w) * r, yt + y.y + Math.sin(w) * r, z]; }), Array(15).fill(.032), Array(15).fill(.032), noir, [0, 0, 1], 5);
        const p = tete([.98, y.y / T[1] * .9, .1]); tube([[x * (y.x + r), yt + y.y, z], [x * p[0] * 1.03, yt + y.y, p[2]]], [.028, .028], [.028, .028], noir, H, 5);
      }
      tube([[-(y.x - r), yt + y.y, z], [y.x - r, yt + y.y, z]], [.03, .03], [.03, .03], noir, H, 5);
    }
    if (porte.includes('foulard')) {
      // Le cou est la hauteur la plus étroite entre le corps et la tête.
      let yk = yc, min = 9;
      for (let i = 0; i <= 10; i++) { const y = yc + C[1] * .35 + (yt - T[1] * .35 - yc - C[1] * .35) * i / 10, r = rayon(y, .4); if (r < min) { min = r; yk = y; } }
      const ch = courbe(19, t => { const w = t * Math.PI * 2, r = rayon(yk, w) + .03; return [Math.sin(w) * r, yk - .04 * Math.cos(w), .02 + Math.cos(w) * r]; });
      tube(ch, Array(19).fill(.1), Array(19).fill(.12), i => (i % 4 < 2 ? ca : cv), H, 6);
      const w = -.35, r = rayon(yk, w) + .1, p = [Math.sin(w) * r, yk - .04, .02 + Math.cos(w) * r];
      tube([p, add(p, [-.03, -.2, .07]), add(p, [-.05, -.4, .06])], [.09, .12, .13], [.05, .04, .03], i => (i ? cv : ca), [0, .1, 1]);
    }
    return new Float32Array(o);
  }
  function touche(O, d, [a, b, c]) { // rayon / triangle
    const u = add(b, a, -1), v = add(c, a, -1), h = cross(d, v), k = dot(u, h);
    if (Math.abs(k) < 1e-7) return 0;
    const s = add(O, a, -1), x = dot(s, h) / k; if (x < 0 || x > 1) return 0;
    const g = cross(s, u), y = dot(d, g) / k; if (y < 0 || x + y > 1) return 0;
    return dot(v, g) / k;
  }
  function visage(f) {
    const m = f.mesures, B = CORPS[f.corps], L = B.t[0] * m.largeur, h = B.t[1] * m.hauteur;
    const r = Math.min(.2 * m.yeux, h * .34);
    return { r, x: Math.max(L * m.ecart, r * 1.35), y: m.regard * h, h };
  }

  // ---------- Dessins à plat : visage, ventre, flanc ----------
  function peindre(cv2, f, expression, taille = 1024) {
    const S = taille / 2, x = cv2.getContext('2d'), P = PALETTES[f.palette], [cp, cv, ca, ct] = P;
    cv2.width = cv2.height = taille;
    const sombre = clair(cp) < .45, trait = sombre ? cv : ct, V = visage(f), r = V.r;
    const zone = (i, j, e) => { x.setTransform(S / 2 / e, 0, 0, -S / 2 / e, S * i + S / 2, S * j + S / 2); x.lineCap = x.lineJoin = 'round'; };
    const ov = (X, Y, a, b, c) => { x.fillStyle = c; x.beginPath(); x.ellipse(X, Y, a, b, 0, 0, 7); x.fill(); };
    const ligne = (c, l, fn) => { x.strokeStyle = c; x.lineWidth = l; x.beginPath(); fn(); x.stroke(); };
    zone(0, 0, 1);
    // Joues
    for (const s of [-1, 1]) ov(s * (V.x + r * 1.05), V.y - r * 1.5, r * .5, r * .32, ca);
    // Yeux
    const E = expression, g = E === 'curieux' ? 1.14 : 1, ry = r * 1.25 * g, rx = r * g;
    for (const s of [-1, 1]) {
      const X = s * V.x, Y = V.y;
      if (E === 'content') { ligne(trait, r * .34, () => x.arc(X, Y - r * .35, r * .8, .35, Math.PI - .35)); continue; }
      if (E === 'endormi') { ligne(trait, r * .3, () => x.arc(X, Y + r * .35, r * .8, Math.PI + .4, -.4)); continue; }
      x.save(); x.beginPath(); x.ellipse(X, Y, rx, ry, 0, 0, 7); x.clip();
      oeil(X, Y, rx, ry, s);
      if (E === 'boudeur') { x.fillStyle = teinte(cp, -.16); x.fillRect(X - 2 * r, Y + ry * .28, 4 * r, 2 * r); }
      x.restore();
      if (E === 'boudeur') { ligne(trait, r * .16, () => { x.moveTo(X - rx * .95, Y + ry * .28); x.lineTo(X + rx * .95, Y + ry * .28); }); ligne(trait, r * .24, () => { x.moveTo(X - s * r * .6, Y + ry * 1.12); x.lineTo(X + s * r * .6, Y + ry * 1.42); }); }
      if (E === 'curieux') ligne(trait, r * .22, () => x.arc(X, Y + ry * (s > 0 ? .75 : .5), r * .75, .9, Math.PI - .9));
    }
    function oeil(X, Y, a, b, s) {
      const blanc = '#fffaf0', w = -a * .1, st = f.yeux, iris = clair(ca) > .72 ? teinte(ca, -.12) : ca;
      const nu = st === 'perles' || st === 'points' || st === 'reflets';
      ov(X, Y, a, b, nu ? (sombre ? blanc : ct) : blanc);
      if (nu && sombre) ov(X, Y, a * .82, b * .84, ct);
      if (st === 'reflets') { ov(X, Y - b * .5, a * .62, b * .34, ca); ov(X + a * .3, Y - b * .05, a * .13, a * .13, '#fff'); }
      if (st === 'ovales') { ov(X + w, Y, a * .74, b * .8, iris); ov(X + w, Y, a * .4, b * .48, ct); }
      if (st === 'losanges') { ov(X + w, Y, a * .76, b * .86, iris); poly([[0, b * .5], [a * .36, 0], [0, -b * .5], [-a * .36, 0]], X + w, Y, ct); }
      if (st === 'étoiles') { etoile(X + w, Y, a * .78, iris); ov(X + w, Y, a * .2, a * .22, ct); }
      if (st === 'fente') { ov(X + w, Y, a * .8, b * .86, iris); ov(X + w, Y, a * .17, b * .6, ct); }
      if (st === 'anneaux') { ov(X + w, Y, a * .74, b * .74, ct); ov(X + w, Y, a * .5, b * .5, iris); ov(X + w, Y, a * .26, b * .26, ct); }
      if (st === 'cœurs') { ov(X + w, Y, a * .8, b * .84, ct); coeur(X + w, Y - a * .04, a * .55, ca); }
      if (st === 'bicolores') { ov(X + w, Y, a * .76, b * .82, s > 0 ? iris : '#5aa7d6'); ov(X + w, Y, a * .4, b * .46, ct); }
      const k = st === 'points' ? .2 : .29;
      ov(X - a * .3, Y + b * .4, a * k, a * k, '#fff');
    }
    // Bouche
    const by = V.y - r * 1.25, l = r * .2, w = r * .72;
    if (E === 'content') {
      x.fillStyle = sombre ? '#3a1420' : ct; x.beginPath(); x.moveTo(-w, by + r * .15); x.quadraticCurveTo(0, by + r * .02, w, by + r * .15); x.bezierCurveTo(w, by - r * 1.15, -w, by - r * 1.15, -w, by + r * .15); x.fill();
      ov(0, by - r * .55, w * .48, r * .22, '#ff8f9c');
    } else if (E === 'endormi' || E === 'curieux') ov(0, by - r * .2, r * .2, r * .26, trait);
    else if (E === 'boudeur') ligne(trait, l, () => { x.moveTo(-w * .7, by - r * .35); x.quadraticCurveTo(0, by + r * .3, w * .7, by - r * .35); });
    else if (f.bouche === 'chat') ligne(trait, l, () => { x.moveTo(-w, by); x.quadraticCurveTo(-w * .5, by - r * .62, 0, by); x.quadraticCurveTo(w * .5, by - r * .62, w, by); });
    else if (f.bouche === 'coin') ligne(trait, l, () => { x.moveTo(-w * .7, by - r * .2); x.quadraticCurveTo(w * .4, by - r * .5, w * .9, by + r * .15); });
    else {
      if (f.bouche === 'croc') poly([[0, 0], [r * .3, 0], [r * .15, -r * .38]], w * .22, by - r * .24, '#fffaf0');
      ligne(trait, l, () => { x.moveTo(-w, by); x.quadraticCurveTo(0, by - r * .62, w, by); });
    }
    // Ventre
    zone(1, 0, 1);
    const B = CORPS[f.corps]; ov(0, -.08, B.c[0] * f.mesures.corpulence * .54, B.c[1] * .82, cv);
    // Flanc
    zone(0, 1, .75);
    const M = .3 * f.mesures.motif;
    ({
      'uni': () => {}, 'étoile': () => etoile(0, 0, M, ca), 'cœur': () => coeur(0, 0, M * .85, ca),
      'lune': () => { ov(0, 0, M * .9, M * .9, ca); x.globalCompositeOperation = 'destination-out'; ov(-M * .38, M * .26, M * .74, M * .74, '#000'); x.globalCompositeOperation = 'source-over'; },
      'rayures': () => { for (const i of [-1, 0, 1]) ligne(ca, M * .26, () => { x.moveTo(i * M * .72, M * 1.1); x.quadraticCurveTo(i * M * .72 + M * .2, 0, i * M * .72, -M * (i ? .5 : .8)); }); },
      'vague': () => ligne(ca, M * .34, () => { x.moveTo(-.62, 0); for (let i = 0; i < 4; i++) x.quadraticCurveTo(-.62 + .31 * i + .155, (i % 2 ? -1 : 1) * M * 1.1, -.62 + .31 * (i + 1), 0); }),
      'pois': () => [[-.3, .15, .3], [.05, .28, .22], [.02, -.08, .36], [.36, .1, .26], [-.28, -.22, .2], [.32, -.24, .2]].forEach(([a, b, c]) => ov(a, b, c * M, c * M, ca)),
      'goutte': () => { x.fillStyle = ca; x.beginPath(); x.moveTo(0, M); x.bezierCurveTo(M * .3, M * .4, M * .7, 0, M * .62, -M * .4); x.arc(0, -M * .35, M * .62, 0, Math.PI, true); x.bezierCurveTo(-M * .7, 0, -M * .3, M * .4, 0, M); x.fill(); },
      'fleur': () => { for (let i = 0; i < 5; i++) ov(Math.sin(i * 1.257) * M * .55, Math.cos(i * 1.257) * M * .55, M * .4, M * .4, ca); ov(0, 0, M * .32, M * .32, cv); },
      'nuage': () => { ov(-M * .6, -M * .1, M * .45, M * .4, cv); ov(0, M * .15, M * .6, M * .55, cv); ov(M * .65, -M * .1, M * .42, M * .38, cv); x.fillRect(-M * .6, -M * .5, M * 1.25, M * .45); },
      'triangles': () => [-1, 0, 1].forEach(i => poly([[-M * .36, -M * .3], [M * .36, -M * .3], [0, M * .4]], i * M * .85, i ? M * .1 : M * .3, ca)),
      'anneau': () => { ov(0, 0, M * .9, M * .9, ca); ov(0, 0, M * .6, M * .6, cp); ov(0, 0, M * .3, M * .3, ca); },
      'losanges': () => [-1, 0, 1].forEach(i => poly([[0, M * .5], [M * .3, 0], [0, -M * .5], [-M * .3, 0]], i * M * .78, 0, i ? ca : cv)),
      'feuille': () => { x.fillStyle = ca; x.beginPath(); x.moveTo(-M, -M * .5); x.quadraticCurveTo(-M * .5, M * .9, M, M * .6); x.quadraticCurveTo(M * .7, -M * .8, -M, -M * .5); x.fill(); ligne(cv, M * .1, () => { x.moveTo(-M * .7, -M * .35); x.quadraticCurveTo(0, 0, M * .55, M * .35); }); },
      'taches': () => { ov(-.2, .16, M * .85, M * .6, ca); ov(.3, -.05, M * .6, M * .72, ca); ov(-.12, -.28, M * .4, M * .3, ca); },
    })[f.motif]();
    x.setTransform(1, 0, 0, 1, 0, 0);

    function poly(pts, X, Y, c) { x.fillStyle = c; x.beginPath(); pts.forEach(p => x.lineTo(X + p[0], Y + p[1])); x.fill(); }
    function etoile(X, Y, R, c) { poly(Array.from({ length: 10 }, (_, i) => { const w = Math.PI / 2 + i * Math.PI / 5, q = i % 2 ? R * .5 : R; return [Math.cos(w) * q, Math.sin(w) * q]; }), X, Y, c); }
    function coeur(X, Y, R, c) { x.fillStyle = c; x.beginPath(); x.moveTo(X, Y - R); x.bezierCurveTo(X - R * 1.7, Y + R * .1, X - R * .8, Y + R * 1.3, X, Y + R * .45); x.bezierCurveTo(X + R * .8, Y + R * 1.3, X + R * 1.7, Y + R * .1, X, Y - R); x.fill(); }
  }
  function teinte(h, t) { const c = mix(rvb(h), t < 0 ? [.1, .05, .2] : [1, 1, 1], Math.abs(t)); return `rgb(${c.map(v => Math.round(v * 255))})`; }

  // ---------- Rendu WebGL : un seul contexte, recopié dans les vignettes ----------
  function atelier() {
    const toile = document.createElement('canvas'), dessin = document.createElement('canvas');
    const gl = toile.getContext('webgl', { antialias: true, alpha: true, premultipliedAlpha: true });
    if (!gl) return null;
    const VS = `attribute vec3 p,n,c,u;attribute vec2 v;uniform vec2 rot,tilt;uniform vec4 cam;uniform float souffle;
      varying vec3 N,Cc,U;varying vec2 W;
      vec3 tourne(vec3 a){a=vec3(a.x*rot.x+a.z*rot.y,a.y,-a.x*rot.y+a.z*rot.x);return vec3(a.x,a.y*tilt.x-a.z*tilt.y,a.y*tilt.y+a.z*tilt.x);}
      void main(){vec3 q=p;q.y*=1.+souffle;q.xz*=1.-souffle*.6;q=tourne(q);N=tourne(n);Cc=c;U=u;W=v;
      gl_Position=vec4((q.xy-cam.xy)*cam.z,-q.z*.2,1.);}`;
    const FS = `precision mediump float;varying vec3 N,Cc,U;varying vec2 W;uniform sampler2D t;uniform float ombre;
      float dans(vec2 a){vec2 b=step(vec2(.004),a)*step(a,vec2(.996));return b.x*b.y;}
      void main(){vec3 n=normalize(N);if(n.z<0.)n=-n;
      vec4 a=texture2D(t,(U.xy+vec2(max(U.z,0.),0.))*.5)*dans(U.xy)*step(-.5,U.z);
      vec4 b=texture2D(t,(W+vec2(0.,1.))*.5)*dans(W);
      vec3 c=Cc*(1.-b.a)+b.rgb;c=c*(1.-a.a)+a.rgb;
      float d=dot(n,normalize(vec3(-.45,.8,.55)));
      c*=mix(vec3(.62,.58,.74),vec3(1.06),smoothstep(-.55,.75,d));
      gl_FragColor=vec4(mix(c,vec3(.22,.09,.18),ombre),1.);}`;
    const pg = gl.createProgram();
    for (const [t, s] of [[gl.VERTEX_SHADER, VS], [gl.FRAGMENT_SHADER, FS]]) {
      const h = gl.createShader(t); gl.shaderSource(h, s); gl.compileShader(h);
      if (!gl.getShaderParameter(h, gl.COMPILE_STATUS)) throw Error(gl.getShaderInfoLog(h));
      gl.attachShader(pg, h);
    }
    gl.linkProgram(pg); gl.useProgram(pg); gl.enable(gl.DEPTH_TEST);
    const U = n => gl.getUniformLocation(pg, n);
    const TILT = .13;

    // Prépare un Mochi une fois, puis on peut le dessiner sous tous les angles.
    function prepare(f, { expression = 'neutre', porte = [], dessin: taille = 1024 } = {}) {
      const s = maillage(f, porte), tampon = gl.createBuffer(), tex = gl.createTexture();
      gl.bindBuffer(gl.ARRAY_BUFFER, tampon); gl.bufferData(gl.ARRAY_BUFFER, s, gl.STATIC_DRAW);
      const o = { s, n: s.length / PAS, tampon, tex, libere() { gl.deleteBuffer(tampon); gl.deleteTexture(tex); } };
      o.change = e => {
        peindre(dessin, f, e, taille);
        gl.bindTexture(gl.TEXTURE_2D, tex); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, dessin); gl.generateMipmap(gl.TEXTURE_2D);
        for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]]) gl.texParameteri(gl.TEXTURE_2D, k, v);
      };
      o.change(expression);
      return o;
    }
    // Cadre le modèle dans la vignette ; sans cadre fourni, le calcule pour cet angle.
    function cadre(o, lacet) {
      const c = Math.cos(lacet), s = Math.sin(lacet), a = Math.cos(TILT), b = Math.sin(TILT); let x0 = 9, x1 = -9, y0 = 9, y1 = -9;
      for (let i = 0; i < o.s.length; i += PAS) {
        const x = o.s[i] * c + o.s[i + 2] * s, z = -o.s[i] * s + o.s[i + 2] * c, y = o.s[i + 1] * a - z * b;
        x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
      }
      return [(x0 + x1) / 2, (y0 + y1) / 2, Math.min(.86, 1.86 / Math.max(x1 - x0, y1 - y0))];
    }
    function rend(o, cible, { lacet = -.6, souffle = 0, silhouette = false, cam } = {}) {
      const px = cible.width; toile.width !== px * 2 && (toile.width = toile.height = px * 2);
      gl.viewport(0, 0, px * 2, px * 2); gl.clearColor(0, 0, 0, 0); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
      gl.bindBuffer(gl.ARRAY_BUFFER, o.tampon); gl.bindTexture(gl.TEXTURE_2D, o.tex);
      let d = 0; for (const [n, k] of [['p', 3], ['n', 3], ['c', 3], ['u', 3], ['v', 2]]) { const l = gl.getAttribLocation(pg, n); gl.enableVertexAttribArray(l); gl.vertexAttribPointer(l, k, gl.FLOAT, false, PAS * 4, d * 4); d += k; }
      const [x, y, z] = cam || cadre(o, lacet);
      gl.uniform2f(U('rot'), Math.cos(lacet), Math.sin(lacet)); gl.uniform2f(U('tilt'), Math.cos(TILT), Math.sin(TILT));
      gl.uniform4f(U('cam'), x, y, z, 0); gl.uniform1f(U('souffle'), souffle); gl.uniform1f(U('ombre'), silhouette ? 1 : 0);
      gl.drawArrays(gl.TRIANGLES, 0, o.n);
      const g = cible.getContext('2d'); g.clearRect(0, 0, px, px);
      if (!silhouette) { // ombre au sol
        const sol = px * (.5 + y * z / 2); g.save(); g.translate(px * (.5 - x * z / 2), sol); g.scale(1, .22);
        const q = g.createRadialGradient(0, 0, 0, 0, 0, px * .42 * z / .8); q.addColorStop(0, 'rgba(60,20,50,.34)'); q.addColorStop(1, 'rgba(60,20,50,0)');
        g.fillStyle = q; g.fillRect(-px, -px * 2, px * 2, px * 4); g.restore();
      }
      g.imageSmoothingQuality = 'high'; g.drawImage(toile, 0, 0, px, px);
    }
    return { prepare, rend, cadre };
  }

  return { fiche, maillage, atelier, graineNeuve, combinaisons, teinte, PALETTES, CARACTERES, EXPRESSIONS, ACCESSOIRES, PAS };
})();
if (typeof module !== 'undefined') module.exports = Mochi;
