package org.moflo.core

/** Ce que la créature veut dire. Les mots changent avec la langue, l'âge et le caractère. */
enum class Say {
    BIRTH, HELLO, MISSED, WAITED, MORNING, EVENING, SLEEPING, YUM, FAVORITE, YUCK, FULL, GAME, WHIM, PROUD, LOVED,
    HOW, NAME, COMFORT, JOY, LATER, GOODNIGHT, THANKS, YES, NO, SCOLDED, BYE, STAY, HELP, TOPIC_NEW, TOPIC_OLD, ASK, TRICK_NO, PRAISED, UNKNOWN, HUNGRY,
    CARRIED, HELD, DIZZY, SLIDE, GIFT, TAKEN, KEPT, BRING, GLASS, FIVE, CLAP, SALUTE, SALUTED, LEARNING, LEARNED,
    DRAW, DRAWN, FRAMED, DEAR, NICKED, RECALL,
    SHOW, SOLO, OPINION, LINK, STORY, FRIEND, BED, TUCKED, DARK, DREAM, GREW,
    SPRING, SUMMER, AUTUMN, WINTER, NEWYEAR, PARTY, WISH, RIPE, GARDEN, PICKED, SMELLED,
}

/** Ce qu'il lance pendant un duel. */
enum class Retort { START, MINE, YOURS, TICKLED, LUCKY, WON, LOST, EVEN }

/** Une question que la créature pose, et ce qu'elle attend. */
data class Line(val text: String, val offer: Offer = Offer.NONE)

/**
 * Les phrases. Un bébé ne parle pas encore : il babille avec les syllabes de
 * son nom. Enfant, il dit deux ou trois mots. Adulte, des phrases.
 */
class Speech(private val lang: Lang) {
    private var last = ""

    fun line(say: Say, life: Life, topic: Topic? = null, random: Double = Math.random(), friend: String = ""): Line {
        if (life.stage == Stage.BABY) return Line(babble(life.sheet, say, random))
        val all = book.getValue(lang).getValue(say)
        val (kid, grown) = all.split("//").let { it[0] to it.getOrElse(1) { _ -> it[0] } }
        val pool = (if (life.stage == Stage.KID) kid else grown).split('|').map { it.trim() }
        // Jamais deux fois de suite la même.
        val free = pool.filter { it != last }.ifEmpty { pool }
        var text = free[(random * free.size).toInt().coerceIn(0, free.size - 1)]
        last = text
        if (say == Say.DREAM) dreamt(life.dream).let { (a, b) -> text = text.replace("{a}", a).replace("{b}", b) }
        if (say == Say.LINK || say == Say.STORY) {
            // Deux choses de sa vie, prises parmi ce qu'il connaît.
            val known = life.interests.filter { it != topic }.map(::name) + life.found.map(::name) + listOf(t("une chaussette", "a sock", "un calcetín"), t("la lune", "the moon", "la luna"))
            text = text.replace("{b}", known[(random * 7919 % 1 * known.size).toInt()])
        }
        text = text.replace("{friend}", friend.ifEmpty { t("un copain", "a friend", "un amigo") }).replace("{name}", life.called).replace("{dear}", dear(life.dear.coerceAtLeast(0))).replace("{topic}", topic?.let { name(it) } ?: "").let { t -> val i = t.indexOfFirst { it.isLetter() }; if (i < 0) t else t.replaceRange(i, i + 1, t[i].uppercase()) }
        // Un nom glissé en tête de phrase prend sa majuscule.
        if (say in MIXED) text = Regex("([.!?…] [¡¿]?|[¡¿])(\\p{Ll})").replace(text) { it.groupValues[1] + it.groupValues[2].uppercase() }
        // Le petit nom qu'il t'a donné revient de temps en temps, pas à chaque phrase.
        if (life.dear >= 0 && say in CALLS && random * 53 % 1 < .35) text = t("${dear(life.dear)} ! $text", "${dear(life.dear)}! $text", "¡${dear(life.dear)}! $text")
        else if (life.stage == Stage.GROWN && say !in GRAVE && random * 97 % 1 < .3) text = habit(text, life.sheet.temper)
        return Line(text, when (say) { Say.HUNGRY -> Offer.FOOD; Say.ASK, Say.TOPIC_OLD -> Offer.TALK; Say.BRING -> Offer.PLAY; else -> Offer.NONE })
    }

    /** Une chose qu'il a lue. */
    fun fact(f: Fact, life: Life, random: Double = Math.random()): Line {
        val open = (if (life.stage == Stage.KID) t("J’ai lu !|Écoute !", "I read this!|Listen!", "¡Lo leí!|¡Escucha!") else t("Tu savais ?|J’ai lu un truc.|C’est dans mon livre.", "Did you know?|I read something.|It’s in my book.", "¿Sabías?|Leí algo.|Está en mi libro.")).split('|')
        return Line(open[(random * open.size).toInt().coerceIn(0, open.size - 1)] + " " + f.text(lang))
    }

    private fun aged(life: Life, text: String, random: Double): Line {
        if (life.stage == Stage.BABY) return Line(babble(life.sheet, Say.GIFT, random))
        val (kid, grown) = text.split("//").map { it.trim() }
        return Line(if (life.stage == Stage.KID) kid else grown)
    }
    fun name(k: Rank) = ranks.getValue(lang)[k.ordinal]
    fun retort(r: Retort, life: Life, random: Double = Math.random()): Line = retorts.getValue(lang)[r.ordinal].split("//").let { (kid, grown) ->
        fun one(s: String) = s.split('|').let { it[(random * it.size).toInt().coerceIn(0, it.size - 1)].trim() }
        aged(life, one(kid) + " // " + one(grown), random)
    }
    private fun row(c: Chapter) = chapters.getValue(lang)[c.tale.ordinal * Tale.CHAPTERS + c.number - 1].split('|').map { it.trim() }

    /** Un chapitre : ce qu'il en dit, ce qu'il faut faire, ce qui se passe, et ce qu'il espère pour demain. */
    fun opens(c: Chapter, life: Life, random: Double = Math.random()) = aged(life, row(c)[0], random)
    fun prompt(c: Chapter) = row(c)[1]
    fun outcome(c: Chapter) = row(c)[2]
    fun after(c: Chapter, life: Life, random: Double = Math.random()) = aged(life, row(c)[3], random)
    fun name(t: Tale) = tales.getValue(lang)[t.ordinal]

    /** Un visiteur : son nom, ce qu'il en pense. */
    fun name(c: Caller) = callers.getValue(lang)[c.ordinal]
    fun about(c: Caller, life: Life, random: Double = Math.random()) = aged(life, remarks.getValue(lang)[c.ordinal], random)

    /** Un tic de langage selon le caractère. */
    private fun habit(t: String, temper: String) = when (lang) {
        Lang.FR -> when (temper) { "taquin" -> "$t Hihi."; "rêveur" -> "Hmm… $t"; "gourmand" -> "$t Miam."; "timide" -> "Euh… $t"; "curieux" -> "Oh ! $t"; else -> "Pff. $t" }
        Lang.EN -> when (temper) { "taquin" -> "$t Hehe."; "rêveur" -> "Hmm… $t"; "gourmand" -> "$t Yum."; "timide" -> "Um… $t"; "curieux" -> "Ooh! $t"; else -> "Pfft. $t" }
        Lang.ES -> when (temper) { "taquin" -> "$t Jiji."; "rêveur" -> "Mmm… $t"; "gourmand" -> "$t Ñam."; "timide" -> "Eh… $t"; "curieux" -> "¡Oh! $t"; else -> "Bah. $t" }
    }

    private fun babble(s: Sheet, say: Say, random: Double): String {
        val a = s.name.take(2).lowercase(); val b = s.name.drop(2).take(2).lowercase()
        val end = when (say) { Say.HOW, Say.ASK, Say.UNKNOWN, Say.WHIM, Say.HUNGRY, Say.NAME, Say.BRING, Say.SALUTE -> " ?"; Say.SLEEPING, Say.COMFORT, Say.GOODNIGHT, Say.STAY, Say.HELD, Say.DIZZY, Say.BED, Say.TUCKED, Say.DARK, Say.DREAM -> "…"; else -> " !" }
        val r = Rng((random * 1e6).toInt())
        val w = List(1 + r.int(2)) { List(1 + r.int(3)) { if (r.next() < .6) a else b }.joinToString("") }.joinToString(" ")
        val t = if (lang == Lang.FR) w + end else w + end.trim()
        return t.replaceFirstChar { it.uppercase() }
    }

    fun name(p: Plant) = plants.getValue(lang)[p.ordinal]
    fun name(s: Season) = when (s) { Season.SPRING -> t("printemps", "spring", "primavera"); Season.SUMMER -> t("été", "summer", "verano"); Season.AUTUMN -> t("automne", "fall", "otoño"); Season.WINTER -> t("hiver", "winter", "invierno") }
    /** « 3 mois », « 1 an », « 2 ans et 5 mois ». */
    fun age(p: Party): String {
        val y = p.months / 12; val m = p.months % 12
        val years = "$y " + if (y == 1) t("an", "year", "año") else t("ans", "years", "años"); val months = "$m " + if (m == 1) t("mois", "month", "mes") else t("mois", "months", "meses")
        return if (y == 0) months else if (m == 0) years else years + t(" et ", " and ", " y ") + months
    }

    fun name(t: Topic) = topics.getValue(lang)[t.ordinal]
    fun name(t: Trick) = tricks.getValue(lang)[t.ordinal]
    fun name(f: Food) = foods.getValue(lang)[f.ordinal]
    fun name(g: Gift) = gifts.getValue(lang)[g.ordinal]
    fun name(z: Zone) = zones.getValue(lang)[z.ordinal]
    /** Les deux images d'un rêve, en mots. */
    fun dreamt(dream: String): Pair<String, String> {
        fun word(p: String): String { val arg = p.substringAfter(':'); return when (p.substringBefore(':')) {
            "FOOD" -> name(Food.valueOf(arg)).let { if (lang == Lang.EN) "a giant $it" else it }
            "GIFT" -> name(Gift.valueOf(arg)); "TOPIC" -> name(Topic.valueOf(arg)); "FRIEND" -> arg
            "PENCIL" -> t("un crayon géant", "a giant pencil", "un lápiz gigante"); "BALL" -> t("un ballon", "a ball", "una pelota"); "SONG" -> t("une chanson", "a song", "una canción")
            else -> t("toi", "you", "tú")
        } }
        val p = dream.split('+')
        return word(p[0]) to word(p.getOrElse(1) { "" })
    }

    /** Où il en est, en une phrase : jamais une jauge. */
    fun need(n: Need) = needs.getValue(lang)[n.ordinal]
    fun name(k: Talent) = talents.getValue(lang)[k.ordinal]
    /** Ce que chaque palier lui permet, de 1 à 3. */
    fun able(k: Talent, rank: Int) = ables.getValue(lang)[k.ordinal * Path.RANKS + rank - 1]
    /** Comment l'aider à avancer. */
    fun how(k: Talent) = hows.getValue(lang)[k.ordinal]
    fun season(i: Int) = seasons.getValue(lang)[i - 1]

    /** Le petit nom qu'il te donne. */
    fun dear(i: Int) = dears.getValue(lang)[i.coerceIn(0, Brain.DEARS - 1)]
    fun temper(t: String) = tempers.getValue(lang)[Catalog.tempers.indexOf(t)]

    /** Ce que fait la créature, sans son nom : widget et carnet. */
    fun doing(a: Activity) = doing.getValue(lang)[a.ordinal]

    /** Une ligne du carnet. */
    fun note(m: Memory): String {
        fun pick(vararg s: String) = s[(m.at / MINUTE % s.size).toInt()]
        return when (m.event) {
            Event.BORN -> pick(t("Est sorti de son œuf.", "Hatched from the egg.", "Salió de su huevo."))
            Event.WAITED -> pick(t("T’attendait déjà.", "Was already waiting for you.", "Ya te esperaba."), t("A guetté près de la vitre.", "Kept watch by the glass.", "Estuvo atento junto al vidrio."))
            Event.DID -> if (m.arg.startsWith("STUDY:")) Topic.valueOf(m.arg.drop(6)).let { t("A longuement étudié un truc : ${name(it)}.", "Spent ages studying a thing about ${name(it)}.", "Estudió un buen rato algo sobre ${name(it)}.") } else did.getValue(lang)[Activity.valueOf(m.arg).ordinal].split('|').let { it[(m.at / MINUTE % it.size).toInt()] }
            Event.TASTED -> name(Food.valueOf(m.arg.drop(1))).let { f -> when (m.arg[0]) { '+' -> t("A goûté $f. Le bonheur.", "Tried $f. Pure joy.", "Probó $f. Pura felicidad."); '-' -> t("A goûté $f. Pas convaincu.", "Tried $f. Not convinced.", "Probó $f. No le convence."); else -> t("A goûté $f.", "Tried $f.", "Probó $f.") } }
            Event.TRICK -> name(Trick.valueOf(m.arg)).let { t("Sait maintenant : $it.", "Has learned to $it.", "Ya sabe $it.") }
            Event.TOPIC -> name(Topic.valueOf(m.arg)).let { t("Nouvelle passion : $it.", "New passion: $it.", "Nueva pasión: $it.") }
            Event.MET -> t("A joué dans la cour avec ${m.arg}.", "Played in the yard with ${m.arg}.", "Jugó en el patio con ${m.arg}.")
            Event.RECORD -> m.arg.substringAfter(':').let { n -> when (Game.valueOf(m.arg.substringBefore(':'))) {
                Game.MATCH -> (Rank.entries.find { it.name == n } ?: Rank.SEED).let { k -> t("Au duel, tu es passé au rang « ${name(k)} ».", "In the duel, you reached the rank “${name(k)}”.", "En el duelo, subiste al rango «${name(k)}».") }
                Game.PASS -> t("Record à vous deux : $n passes.", "Your record together: $n passes.", "Récord de los dos: $n pases.")
                Game.BOXES -> t("Retrouvé $n fois de suite sous les cartons.", "Found $n times in a row under the boxes.", "Lo encontraste $n veces seguidas bajo las cajas.")
                Game.ECHO -> t("Une suite de $n gestes, sans se tromper.", "A chain of $n moves, no mistakes.", "Una serie de $n gestos, sin error.")
            } }
            Event.GIFT -> name(Gift.valueOf(m.arg)).let { t("T’a offert $it.", "Gave you $it.", "Te regaló $it.") }
            Event.FIRST -> when (First.valueOf(m.arg)) {
                First.HAND -> t("S’est blotti dans ta main. Une première.", "Snuggled up in your hand. A first.", "Se acurrucó en tu mano. Por primera vez.")
                First.NAP -> t("S’est endormi dans ta main.", "Fell asleep in your hand.", "Se durmió en tu mano.")
                First.SALUTE -> t("A appris votre salut secret.", "Learned your secret handshake.", "Aprendió su saludo secreto.")
            }
            Event.DRAWING -> pick(t("A fait un dessin avec toi.", "Made a drawing with you.", "Hizo un dibujo contigo."))
            Event.NICK -> t("Répond maintenant au nom de ${m.arg}.", "Now answers to ${m.arg}.", "Ahora responde al nombre de ${m.arg}.")
            Event.DEAR -> dear(m.arg.toIntOrNull() ?: 0).let { t("T’a trouvé un petit nom : $it.", "Found a nickname for you: $it.", "Te encontró un apodo: $it.") }
            Event.TALENT -> able(Talent.valueOf(m.arg.substringBefore(':')), m.arg.substringAfter(':').toInt()).let { t("Sait maintenant $it.", "Can now $it.", "Ahora sabe $it.") }
            Event.BLOOM -> season(m.arg.toInt())
            Event.PLANT -> when (m.arg) {
                "1" -> t("A planté une graine.", "Planted a seed.", "Plantó una semilla."); "2" -> t("Sa plante a ses premières feuilles.", "The plant has its first leaves.", "A la planta le salieron las primeras hojas.")
                "3" -> t("Sa plante a un bouton. Il ne la quitte plus.", "The plant has a bud. Big news.", "La planta tiene un capullo. Gran noticia."); else -> t("Sa plante a fleuri !", "The plant is in bloom!", "¡La planta floreció!")
            }
            Event.TALE -> m.arg.split(':').let { (a, b) -> outcome(Chapter(Tale.valueOf(a), b.toInt())) }
            Event.ENDING -> outcome(Chapter(Tale.valueOf(m.arg), Tale.CHAPTERS))
            Event.CALL -> passed.getValue(lang)[Caller.valueOf(m.arg).ordinal]
            Event.SEASON -> when (Season.valueOf(m.arg)) {
                Season.SPRING -> t("A vu le printemps arriver.", "Watched spring arrive.", "Vio llegar la primavera.")
                Season.SUMMER -> t("A vu l’été arriver.", "Watched summer arrive.", "Vio llegar el verano.")
                Season.AUTUMN -> t("A vu l’automne arriver.", "Watched fall arrive.", "Vio llegar el otoño.")
                Season.WINTER -> t("A vu l’hiver arriver.", "Watched winter arrive.", "Vio llegar el invierno.")
            }
            Event.PARTY -> t("A soufflé ses bougies avec toi : ${age(Party(m.arg.toInt()))}.", "Blew out the candles with you: ${age(Party(m.arg.toInt()))}.", "Sopló las velas contigo: ${age(Party(m.arg.toInt()))}.")
            Event.CROP -> name(Plant.valueOf(m.arg)).let { t("Votre première récolte de ce genre : $it.", "Your first harvest of its kind: $it.", "Su primera cosecha de este tipo: $it.") }
            Event.SOLO -> t("A fait un dessin en solo.", "Made a drawing all alone.", "Hizo un dibujo por su cuenta.")
            Event.TUCKED -> t("S’est fait border par toi.", "Got tucked in by you.", "Se durmió bien arropado, gracias a ti.")
            Event.DREAM -> dreamt(m.arg).let { (a, b) -> t("A rêvé. Il y avait $a, et $b.", "Had a dream with $a and $b in it.", "Tuvo un sueño. Estaban $a y $b.") }
            Event.STAGE -> if (m.arg == Stage.KID.name) t("A dit ses premiers mots.", "Said the first words.", "Dijo sus primeras palabras.") else t("A bien grandi.", "Is all grown up.", "Ya creció.")
        }
    }

    private fun t(fr: String, en: String, es: String) = when (lang) { Lang.FR -> fr; Lang.EN -> en; Lang.ES -> es }

    private companion object {
        /** Jamais de tic de langage ici : on ne plaisante pas avec la tristesse de quelqu'un. */
        val GRAVE = setOf(Say.COMFORT, Say.SCOLDED, Say.SLEEPING, Say.HELP, Say.NAME, Say.GOODNIGHT, Say.HELD, Say.TUCKED, Say.DARK)
        val MIXED = setOf(Say.DREAM, Say.LINK, Say.STORY, Say.OPINION, Say.FRIEND)
        val CALLS = setOf(Say.HELLO, Say.MISSED, Say.WAITED, Say.MORNING, Say.EVENING, Say.BYE, Say.CLAP, Say.SALUTED, Say.TAKEN, Say.JOY)
        fun row(s: String) = s.split('|')
        val topics = mapOf(
            Lang.FR to row("la musique|le sport|les jeux vidéo|les animaux|le dessin|l’espace|la cuisine|l’école|les films|les livres|la nature|la mode|la danse|la mer|la science|les copains"),
            Lang.EN to row("music|sports|video games|animals|drawing|space|food|school|movies|books|nature|fashion|dancing|the sea|science|friends"),
            Lang.ES to row("la música|el deporte|los videojuegos|los animales|el dibujo|el espacio|la cocina|la escuela|las películas|los libros|la naturaleza|la moda|el baile|el mar|la ciencia|los amigos"),
        )
        val tricks = mapOf(
            Lang.FR to row("tourner sur lui-même|sauter|faire coucou|danser|faire une roulade|chanter"),
            Lang.EN to row("spin around|jump|wave|dance|roll over|sing"),
            Lang.ES to row("dar vueltas|saltar|saludar|bailar|dar una voltereta|cantar"),
        )
        val foods = mapOf(
            Lang.FR to row("la fraise|la carotte|le cookie|le fromage|la soupe|la pastèque"),
            Lang.EN to row("strawberry|carrot|cookie|cheese|soup|watermelon"),
            Lang.ES to row("la fresa|la zanahoria|la galleta|el queso|la sopa|la sandía"),
        )
        val gifts = mapOf(
            Lang.FR to row("un caillou|une feuille|une plume|un coquillage|un bouton|un gland|une clé|une bille|une chaussette|un ressort"),
            Lang.EN to row("a pebble|a leaf|a feather|a shell|a button|an acorn|a key|a marble|a sock|a spring"),
            Lang.ES to row("una piedrita|una hoja|una pluma|una concha|un botón|una bellota|una llave|una canica|un calcetín|un resorte"),
        )
        val tales = mapOf(Lang.FR to row("Le cocon|La bouteille|La cabane"), Lang.EN to row("The cocoon|The bottle|The hut"), Lang.ES to row("El capullo|La botella|La cabaña"))
        val callers = mapOf(
            Lang.FR to row("un escargot|une coccinelle|un rouge-gorge|un hérisson|des lucioles|une étoile filante"),
            Lang.EN to row("a snail|a ladybug|a robin|a hedgehog|fireflies|a shooting star"),
            Lang.ES to row("un caracol|una catarina|un petirrojo|un erizo|luciérnagas|una estrella fugaz"),
        )
        val passed = mapOf(
            Lang.FR to row("Un escargot a traversé le rebord de la fenêtre.|Une coccinelle s’est posée sur sa tête.|Un rouge-gorge est venu chanter à la fenêtre.|Un hérisson a traversé la chambre.|Des lucioles sont entrées dans la chambre.|Une étoile filante est passée. Il a fait un vœu."),
            Lang.EN to row("A snail crossed the windowsill.|A ladybug landed on its head.|A robin came to sing at the window.|A hedgehog walked through the room.|Fireflies came into the room.|A shooting star went by. It made a wish."),
            Lang.ES to row("Un caracol cruzó el borde de la ventana.|Una catarina se posó en su cabeza.|Un petirrojo vino a cantar a la ventana.|Un erizo cruzó el cuarto.|Entraron luciérnagas al cuarto.|Pasó una estrella fugaz. Pidió un deseo."),
        )
        val remarks = mapOf(
            Lang.FR to row("Lent ! // Il est parti hier, je crois.|Sur moi ! // Ne bouge plus. Elle m’a choisi.|Cui cui ! // Il chante faux. J’adore.|Ça pique ! // On dirait une brosse avec des pieds.|Lumières ! // Des étoiles qui se sont perdues.|Un vœu ! // Vite, un vœu ! Moi, c’est fait."),
            Lang.EN to row("Slow! // It left yesterday, I think.|On me! // Don’t move. It picked me.|Tweet tweet! // It sings off-key. I love it.|Prickly! // Looks like a brush with feet.|Lights! // Some stars got lost.|A wish! // Quick, a wish! I made mine."),
            Lang.ES to row("¡Lento! // Salió ayer, creo.|¡En mí! // No te muevas. Me eligió a mí.|¡Pío, pío! // Desafina. Me encanta.|¡Pica! // Parece un cepillo con patas.|¡Luces! // Unas estrellas que se perdieron.|¡Un deseo! // ¡Rápido, un deseo! Yo ya pedí el mío."),
        )
        // « ce qu'il dit | ce qu'il faut faire | ce qui se passe | la suite », quatre lignes par histoire.
        private fun lines(s: String) = s.trim().lines().map { it.trim() }
        val chapters = mapOf(
            Lang.FR to lines(
                """
                Oh ! Ça dort ! // J’ai trouvé ça sur une branche. Ça dort, je crois. | Il a rapporté un cocon. Touche-le pour l’accrocher. | Un cocon est accroché sous la fenêtre. | Demain, il bouge ? // Demain, on regarde s’il a bougé ?
                Il bouge ! // Viens voir ! Il a bougé. Je te jure. | Touche le cocon, tout doucement. | Ça remue dans le cocon. | Demain, encore ! // Je vais lui parler tout bas. On regarde encore demain ?
                Il brille ! // Il y a de la lumière dedans. C’est normal, tu crois ? | Le cocon brille. Touche-le. | Le cocon commence à se fendre. | Demain, il sort ? // Je crois que c’est pour demain. Je ne vais pas dormir. Enfin, si.
                Vite ! Vite ! // C’est maintenant ! Viens, vite ! | Le cocon s’ouvre. Touche-le. | Un papillon est sorti du cocon. Il habite ici, maintenant. | Il reste ! // Il reste avec nous. Je lui laisse ma place à la fenêtre.
                Bouteille ! // Une bouteille ! Il y a un papier dedans. | Il a trouvé une bouteille. Touche-la pour la garder. | Une bouteille attend dans un coin. Son bouchon est coincé. | Demain, on ouvre ? // Le bouchon résiste. Demain, on l’ouvre ?
                Ça s’ouvre ! // Le bouchon a bougé cette nuit. À toi l’honneur. | Touche la bouteille pour l’ouvrir. | Dans la bouteille, il y avait la moitié d’une carte. | L’autre bout ? // Il manque l’autre moitié. Demain, je cherche partout.
                Trouvé ! // L’autre moitié ! Elle était sous mon lit. | Touche le morceau de carte pour le recoller. | La carte est entière. Une croix est apparue sur le sol. | Demain, on creuse ? // Demain, on creuse. J’ai déjà une patte prête.
                Là ! Là ! // C’est ici. Vas-y, toi. Moi, je n’ose pas. | Touche la croix sur le sol. | Le trésor : une boussole qui te montre toujours, toi. | C’est toi, là ! // Comme ça, je saurai toujours de quel côté tu es.
                Des planches ! // J’ai trouvé des planches. J’ai une idée. | Touche la planche pour l’aider. | Le plancher de la cabane est posé. | Demain, les murs ! // Demain, on monte les murs ?
                Les murs ! // Tiens ça droit. Voilà. Presque droit. | Touche la planche pour monter les murs. | Les murs de la cabane tiennent debout. | Demain, le toit ! // Ça tient ! Demain, on fait le toit ?
                Le toit ! // Sans toit, c’est juste une clôture. Tu m’aides ? | Touche la planche pour poser le toit. | La cabane a un toit. | Demain, fini ? // Il manque un petit quelque chose. Je trouve ça pour demain.
                Drapeau ! // Un drapeau ! Maintenant, c’est officiel. | Touche le drapeau pour l’accrocher. | La cabane est finie. Vous l’avez construite à deux. | Chez nous ! // C’est chez nous. Toi, tu peux rentrer un doigt.
                """,
            ),
            Lang.EN to lines(
                """
                Oh! It sleeps! // I found this on a branch. I think it’s asleep. | It brought back a cocoon. Tap it to hang it up. | A cocoon is hanging under the window. | Will it move? // Shall we see if it moved, tomorrow?
                It moved! // Come and see! It moved. I swear. | Tap the cocoon, very gently. | Something is wriggling in the cocoon. | Again tomorrow! // I’ll whisper to it tonight. Shall we look again tomorrow?
                It glows! // There’s a light inside. Is that normal? | The cocoon is glowing. Tap it. | The cocoon is starting to crack. | Out tomorrow? // I think it’s tomorrow. I won’t sleep a wink. Well, maybe a few.
                Quick! Quick! // It’s happening! Come quick! | The cocoon is opening. Tap it. | A butterfly came out of the cocoon. It lives here now. | It stays! // It’s staying with us. It can have my spot at the window.
                A bottle! // A bottle! There’s a paper inside. | It found a bottle. Tap it to keep it. | A bottle is waiting in the corner. The cork is stuck. | Open it tomorrow? // The cork won’t budge. Shall we open it tomorrow?
                It opens! // The cork moved last night. You do the honors. | Tap the bottle to open it. | Inside the bottle was half of a map. | Other half? // The other half is missing. I’ll look everywhere tomorrow.
                Found it! // The other half! It was under my bed. | Tap the piece of map to put it back together. | The map is whole. A cross has appeared on the floor. | Dig tomorrow? // Tomorrow, we dig. I have a paw ready.
                There! There! // This is the place. You go. I don’t dare. | Tap the cross on the floor. | The treasure: a compass that always points to you. | That’s you! // Now I’ll always know which way you are.
                Planks! // I found some planks. I have an idea. | Tap the plank to help. | The floor of the hut is down. | Walls tomorrow! // Shall we put up the walls tomorrow?
                The walls! // Hold this straight. There. Almost straight. | Tap the plank to put up the walls. | The walls of the hut are standing. | Roof tomorrow! // It’s holding! Shall we do the roof tomorrow?
                The roof! // Without a roof, it’s just a fence. Will you help? | Tap the plank to put on the roof. | The hut has a roof. | Done tomorrow? // One little thing is missing. I’ll find it for tomorrow.
                A flag! // A flag! Now it’s official. | Tap the flag to put it up. | The hut is finished. You built it together. | Our place! // It’s our place. You can fit one finger in.
                """,
            ),
            Lang.ES to lines(
                """
                ¡Oh! ¡Duerme! // Encontré esto en una rama. Creo que está dormido. | Trajo un capullo. Tócalo para colgarlo. | Hay un capullo colgado bajo la ventana. | ¿Mañana se mueve? // ¿Mañana vemos si se movió?
                ¡Se mueve! // ¡Ven a ver! Se movió. Te lo juro. | Toca el capullo, con mucho cuidado. | Algo se mueve dentro del capullo. | ¡Mañana otra vez! // Le voy a hablar bajito. ¿Mañana vemos otra vez?
                ¡Brilla! // Tiene luz por dentro. ¿Será normal? | El capullo brilla. Tócalo. | El capullo empieza a abrirse. | ¿Mañana sale? // Creo que será mañana. No voy a dormir. Bueno, sí.
                ¡Rápido! ¡Rápido! // ¡Es ahora! ¡Ven, rápido! | El capullo se abre. Tócalo. | Del capullo salió una mariposa. Ahora vive aquí. | ¡Se queda! // Se queda con nosotros. Le dejo mi lugar en la ventana.
                ¡Botella! // ¡Una botella! Tiene un papel adentro. | Encontró una botella. Tócala para guardarla. | Una botella espera en un rincón. El corcho está atorado. | ¿Mañana la abrimos? // El corcho no cede. ¿Mañana la abrimos?
                ¡Se abre! // El corcho se movió anoche. Te toca a ti. | Toca la botella para abrirla. | En la botella estaba la mitad de un mapa. | ¿Y la otra mitad? // Falta la otra mitad. Mañana busco por todos lados.
                ¡La encontré! // ¡La otra mitad! Estaba debajo de mi cama. | Toca el pedazo de mapa para unirlo. | El mapa está completo. Apareció una cruz en el piso. | ¿Mañana cavamos? // Mañana cavamos. Ya tengo una pata lista.
                ¡Ahí! ¡Ahí! // Es aquí. Hazlo tú. Yo no me atrevo. | Toca la cruz en el piso. | El tesoro: una brújula que siempre te señala a ti. | ¡Apunta a ti! // Así siempre sabré de qué lado estás.
                ¡Tablas! // Encontré unas tablas. Tengo una idea. | Toca la tabla para ayudarlo. | El piso de la cabaña está listo. | ¡Mañana, las paredes! // ¿Mañana levantamos las paredes?
                ¡Las paredes! // Sostén esto derecho. Eso. Casi derecho. | Toca la tabla para levantar las paredes. | Las paredes de la cabaña se sostienen. | ¡Mañana, el techo! // ¡Aguanta! ¿Mañana hacemos el techo?
                ¡El techo! // Sin techo, es solo una cerca. ¿Me ayudas? | Toca la tabla para poner el techo. | La cabaña ya tiene techo. | ¿Mañana acabamos? // Falta un detallito. Lo busco para mañana.
                ¡Bandera! // ¡Una bandera! Ahora sí es oficial. | Toca la bandera para ponerla. | La cabaña está terminada. La construyeron entre los dos. | ¡Nuestra casa! // Es nuestra casa. A ti te cabe un dedo.
                """,
            ),
        )
        // Des mots qui vont à tout le monde.
        val dears = mapOf(
            Lang.FR to row("Capitaine|Biscuit|Comète|Bulle|Pépite|Étincelle|Nuage|Noisette"),
            Lang.EN to row("Captain|Biscuit|Comet|Bubble|Nugget|Sparky|Cloud|Peanut"),
            Lang.ES to row("Capi|Galletita|Cometa|Burbuja|Pepita|Chispa|Nube|Avellana"),
        )
        val needs = mapOf(
            Lang.FR to row("Son ventre passe avant tout : il pensera au reste après un goûter.|Il a surtout besoin de repos.|Il apprend encore à te faire confiance. Ta main l’aide.|Il a envie de compagnie, plus que de jouer.|Il se demande si ce qu’il fait te plaît. Un encouragement ferait beaucoup.|Il va bien : le ventre plein, reposé, aimé. C’est là qu’il crée et qu’il apprend le mieux."),
            Lang.EN to row("Its belly comes first: everything else can wait until after a snack.|What it needs most is rest.|It’s still learning to trust you. Your hand helps.|It wants company more than games.|It wonders if you like what it does. A little praise would go a long way.|All is well: fed, rested, loved. That’s when it creates and learns best."),
            Lang.ES to row("Primero la pancita: lo demás puede esperar hasta después de una merienda.|Lo que más necesita es descansar.|Todavía está aprendiendo a confiar en ti. Tu mano ayuda.|Tiene ganas de compañía, más que de jugar.|Se pregunta si te gusta lo que hace. Animarlo un poco ayudaría mucho.|Está bien: con la pancita llena, descansado y querido. Así es como mejor crea y aprende."),
        )
        val ranks = mapOf(Lang.FR to row("Graine|Pousse|Feuille|Bourgeon|Fleur|Fruit|Grand arbre"), Lang.EN to row("Seed|Sprout|Leaf|Bud|Flower|Fruit|Great tree"), Lang.ES to row("Semilla|Brote|Hoja|Capullo|Flor|Fruto|Gran árbol"))
        val retorts = mapOf(
            Lang.FR to listOf("On joue !|Moi, moi ! // Prépare-toi, je me suis entraîné.|Que le meilleur gagne. Moi, donc.", "Boum !|T’as vu ? // Ça, c’était calculé. Presque.|Je m’épate.", "Oh !|Ouah ! // Hé ! C’était mon coup, ça.|D’accord. Impressionnant.", "Hihi ! Arrête ! // Hihi, non, pas les pattes !|C’est… hihi… pas du jeu !", "Encore toi ? // Tu rejoues ? Je m’assieds, alors.|Deux fois de suite, tranquille.",
                "Gagné ! Encore ? // C’était serré. On remet ça ?|J’ai gagné ! Tu m’as fait transpirer.", "Bravo toi ! // Bien joué. Je note tes trucs.|Tu m’as eu. Revanche quand tu veux.", "Pareil ! // Égalité. On est vraiment pareils, nous deux."),
            Lang.EN to listOf("Let’s play!|Me, me! // Get ready, I’ve been practicing.|May the best one win. So, me.", "Boom!|See that? // That was planned. Almost.|I amaze myself.", "Oh!|Wow! // Hey! That was my move.|Okay. Impressive.", "Hee hee! Stop! // Hee hee, not the paws!|That’s… hee hee… not fair!", "You again? // Another go? I’ll sit down, then.|Twice in a row. Sure.",
                "I won! Again? // That was close. Another one?|I won! You made me sweat.", "Go you! // Well played. I’m taking notes.|You got me. Rematch any time.", "Same! // A tie. We really are alike, you and I."),
            Lang.ES to listOf("¡A jugar!|¡Yo, yo! // Prepárate, estuve practicando.|Que gane el mejor. O sea, yo.", "¡Bum!|¿Viste? // Eso estaba calculado. Casi.|Me sorprendo a mí mismo.", "¡Oh!|¡Guau! // ¡Oye! Esa jugada era mía.|Bueno. Impresionante.", "¡Jiji! ¡Para! // ¡Jiji, en las patitas no!|¡Eso… jiji… no se vale!", "¿Otra vez tú? // ¿Juegas de nuevo? Entonces me siento.|Dos veces seguidas, qué tranquilo.",
                "¡Gané! ¿Otra? // Estuvo reñido. ¿Otra vez?|¡Gané! Me hiciste sudar.", "¡Bravo, tú! // Bien jugado. Estoy tomando nota.|Me ganaste. Revancha cuando quieras.", "¡Igual! // Empate. De verdad nos parecemos."),
        )
        val talents = mapOf(Lang.FR to row("Le dessin|Le chant|La balle|La parole|Les copains"), Lang.EN to row("Drawing|Singing|Ball|Talking|Friends"), Lang.ES to row("El dibujo|El canto|La pelota|La palabra|Los amigos"))
        val ables = mapOf(
            Lang.FR to row("ajouter ses propres détails à vos dessins|dessiner tout seul quand tu n’es pas là|peindre de grands tableaux|un deuxième refrain|un troisième refrain|chanter à deux voix|jongler de la tête|tenir la balle en équilibre|tourner sous la balle avant de la rattraper|donner son avis sur tes sujets|relier deux idées qui n’ont rien à voir|inventer des histoires|parler de ses copains|imiter ses copains|dessiner ses copains"),
            Lang.EN to row("add details of its own to your drawings|draw alone while you’re away|paint big pictures|sing a second tune|sing a third tune|sing in two voices|juggle with its head|balance the ball|spin under the ball and catch it|give an opinion on your topics|connect two ideas that have nothing in common|make up stories|talk about its friends|do impressions of its friends|draw its friends"),
            Lang.ES to row("agregar sus propios detalles a sus dibujos|dibujar solo cuando no estás|pintar grandes cuadros|un segundo estribillo|un tercer estribillo|cantar a dos voces|dominar la pelota con la cabeza|mantener la pelota en equilibrio|girar bajo la pelota y atraparla|opinar sobre tus temas|unir dos ideas que no tienen nada que ver|inventar historias|hablar de sus amigos|imitar a sus amigos|dibujar a sus amigos"),
        )
        val hows = mapOf(
            Lang.FR to row("en dessinant avec lui|en l’encourageant quand il chante ou danse|en jouant à la balle et aux cartons|en lui parlant de ce que tu aimes|en rencontrant d’autres Moflos"),
            Lang.EN to row("by drawing together|by cheering when it sings or dances|by playing ball and boxes|by telling it what you like|by meeting other Moflos"),
            Lang.ES to row("dibujando con él|animándolo cuando canta o baila|jugando a la pelota y a las cajas|contándole lo que te gusta|conociendo a otros Moflos"),
        )
        val plants = mapOf(
            Lang.FR to "une carotte|une tulipe|une fraise|un tournesol|une pastèque|de la lavande|une citrouille|un perce-neige".split('|'),
            Lang.EN to "a carrot|a tulip|a strawberry|a sunflower|a watermelon|lavender|a pumpkin|a snowdrop".split('|'),
            Lang.ES to "una zanahoria|un tulipán|una fresa|un girasol|una sandía|lavanda|una calabaza|una campanilla de invierno".split('|'),
        )
        val seasons = mapOf(
            Lang.FR to row("A trouvé sa vocation : elle se voit sur son ventre.|Des taches lui ont poussé sur les flancs.|Un collier de couleur lui entoure le ventre.|Des étoiles sont apparues sur son pelage."),
            Lang.EN to row("Found its calling: it shows on its belly.|Grew spots on its sides.|A ring of colour now circles its belly.|Stars appeared on its coat."),
            Lang.ES to row("Encontró su vocación: se le ve en la pancita.|Le salieron manchas en los costados.|Un collar de color le rodea la pancita.|Le aparecieron estrellas en el pelaje."),
        )
        val zones = mapOf(Lang.FR to row("sur la tête|sur la joue|sur le ventre|dans le dos"), Lang.EN to row("on the head|on the cheek|on the belly|on the back"), Lang.ES to row("en la cabeza|en la mejilla|en la pancita|en la espalda"))
        val tempers = mapOf(Lang.FR to row("taquin|rêveur|gourmand|timide|curieux|grognon"), Lang.EN to row("a bit of a tease|a dreamer|always hungry|shy|curious|grumpy"), Lang.ES to row("de broma fácil|de cabeza en las nubes|de buen diente|de carácter tímido|de naturaleza curiosa|de mal genio"))
        val doing = mapOf(
            Lang.FR to row("Dort|Fait une sieste|Se promène|Regarde par la fenêtre|Chante|Danse|Joue à la balle|Étudie un truc|S’étire|Guette ton arrivée|A un petit creux|Dessine|Lit|Empile des cubes|Arrose sa plante|Range ses trésors"),
            Lang.EN to row("Sleeping|Taking a nap|Wandering around|Looking out the window|Singing|Dancing|Playing ball|Studying a thing|Stretching|Watching for you|Feeling peckish|Drawing|Reading|Stacking blocks|Watering its plant|Sorting its treasures"),
            Lang.ES to row("Duerme|Toma una siesta|Pasea|Mira por la ventana|Canta|Baila|Juega con la pelota|Estudia algo|Se estira|Está esperándote|Tiene hambre|Dibuja|Lee|Apila cubos|Riega su planta|Ordena sus tesoros"),
        )
        val did = mapOf(
            Lang.FR to "A bien dormi.;A fait une sieste.|S’est réveillé, puis rendormi.;A fait le tour de la chambre.;A regardé un pigeon. Longtemps.|A compté les nuages.|A vu passer un chat.;A chanté pour personne.|A inventé un refrain.;A dansé tout seul.|A répété une danse secrète.;A perdu contre la balle.|A battu la balle. De peu.;A étudié un objet mystérieux.;S’est étiré.;T’attendait déjà.;A cherché des miettes.;A dessiné un rond. Très bien, le rond.|A dessiné sur le tapis.;A lu un livre à l’envers.|A lu trois pages. S’est endormi dessus.|A lu la fin en premier.;A construit une tour. Elle est tombée.|A empilé cinq cubes. Record battu.;A arrosé sa plante. Lui a parlé, aussi.;A rangé ses trésors par ordre de préférence.|A regardé vos souvenirs.".split(';'),
            Lang.EN to "Slept well.;Took a nap.|Woke up, then went back to sleep.;Did a lap of the room.;Watched a pigeon. For a long time.|Counted the clouds.|Saw a cat go by.;Sang to nobody.|Made up a chorus.;Danced alone.|Rehearsed a secret dance.;Lost against the ball.|Beat the ball. Barely.;Studied a mysterious object.;Stretched.;Was already waiting for you.;Looked for crumbs.;Drew a circle. A very good circle.|Drew on the rug.;Read a book upside down.|Read three pages. Fell asleep on them.|Read the ending first.;Built a tower. It fell.|Stacked five blocks. A new record.;Watered its plant. Talked to it, too.;Sorted its treasures by preference.|Looked at your memories.".split(';'),
            Lang.ES to "Durmió bien.;Tomó una siesta.|Despertó y se volvió a dormir.;Dio una vuelta por el cuarto.;Miró una paloma. Mucho rato.|Contó las nubes.|Vio pasar un gato.;Cantó para nadie.|Inventó un estribillo.;Bailó sin compañía.|Ensayó un baile secreto.;Perdió contra la pelota.|Le ganó a la pelota. Por poco.;Estudió un objeto misterioso.;Se estiró.;Ya te esperaba.;Buscó migajas.;Dibujó un círculo. Muy buen círculo.|Dibujó en la alfombra.;Leyó un libro al revés.|Leyó tres páginas. Se durmió encima.|Leyó primero el final.;Construyó una torre. Se cayó.|Apiló cinco cubos. Récord.;Regó su planta. También le habló.;Ordenó sus tesoros por preferencia.|Miró sus recuerdos juntos.".split(';'),
        )

        // « enfant // adulte », variantes séparées par « | ».
        private fun table(s: String) = s.trim().lines().associate { l -> l.trim().split("=", limit = 2).let { Say.valueOf(it[0].trim()) to it[1].trim() } }
        val book = mapOf(
            Lang.FR to table(
                """
                BIRTH = Bonjour ! // Bonjour !
                HELLO = Toi !|Coucou !|Encore toi ! // Te revoilà !|Ah, je pensais justement à toi.|Salut ! J’ai trouvé un truc.|Tu tombes bien.
                MISSED = Toi ! Toi !|Enfin toi ! // Te voilà ! J’ai plein de trucs à te raconter.|J’ai gardé ta place.|Oh ! Ta tête m’avait manqué.
                WAITED = Je savais !|Pile à l’heure ! // Je savais que tu viendrais vers cette heure-ci.|Pile à l’heure. Je t’attendais.|J’ai entendu tes pas. Enfin, je crois.
                MORNING = Matin !|Bien dormi ! // Bonjour ! J’ai rêvé d’une patate géante.|Bien dormi ? Moi, comme un caillou.|Le soleil a commencé sans nous.
                EVENING = Presque nuit.|La lune ! // La journée est presque finie. Elle était comment ?|Bientôt l’heure des étoiles.
                SLEEPING = Zzz…|Mmh… // Zzz… pas la patate…|Mmh… cinq minutes…
                YUM = Bon !|Miam ! // Merci, c’est bon.|Miam. Tu cuisines bien.|Ça, j’aime bien.
                FAVORITE = Encore !|Trop bon ! // C’est mon préféré ! Comment tu savais ?|Oh là là. Encore ?|Je pourrais en manger dans mon sommeil.
                YUCK = Beurk.|Bizarre. // C’est… intéressant.|Je vais dire que c’est l’intention qui compte.|Mon ventre a voté non.
                FULL = Plein !|Ventre rond. // Plus de place. Vraiment.|Si je mange encore, je roule.
                GAME = Balle !|À moi !|Gagné ! // Je l’ai !|Tu l’as fait exprès, là.|Revanche !
                WHIM = T’as vu ?|Regarde ! // T’as vu ça ?|Ça, je viens de l’inventer.|Alors ? Alors ?
                PROUD = Je sais faire !|Bravo moi ! // Attends… je sais le faire ! Demande-moi quand tu veux.|Ça y est, c’est mon numéro à moi.
                LOVED = Encore…|Doux.|Là, là ! // Là, exactement là.|Tu as la main chaude.|Je ne bouge plus jamais.
                HOW = Bien ! Et toi ?|Content ! // Bien, maintenant que tu es là. Et toi ?|J’ai connu pire. Un mardi. Et toi ?
                NAME = {name} ! // Moi, c’est {name}. Je suis le seul comme moi.
                COMFORT = Oh. Je reste là.|Viens là. // Oh. Tu veux qu’on reste là, sans rien dire ?|C’est nul, ça. Je reste avec toi.|Tu as le droit d’être comme ça. Je bouge pas.
                JOY = Youpi !|Bravo toi ! // Raconte ! Je veux tous les détails.|Je le savais. Je fais une danse.
                LATER = D’accord.|Plus tard. // Pas de souci. Je garde la balle au chaud.|D’accord. On reste tranquilles.
                GOODNIGHT = Dodo.|Nuit ! // Bonne nuit. Je garde la chambre.|Dors bien. On se raconte nos rêves demain.
                THANKS = De rien !|Hihi. // De rien. Je suis très utile.|Quand tu veux.
                YES = Oui !|D’accord ! // Parfait.|Je le savais.
                NO = Bon.|D’accord. // D’accord, pas de problème.|Très bien, je note.
                SCOLDED = Oh.|Pardon ? // Aïe. On fait la paix ?|Tu as passé une sale journée, toi.
                BYE = À bientôt !|Reviens ! // À tout à l’heure. Je surveille le tapis.|File ! Je te raconterai.
                STAY = Avec toi.|Là. // On est bien, là.|Ne rien faire, c’est ma spécialité.
                HELP = Caresse. Balle. Goûter. // Tu peux me caresser, me lancer la balle, me nourrir ou me raconter ta journée. Si je fais un truc drôle, caresse-moi juste après : je m’en souviendrai.
                TOPIC_NEW = {topic} ? C’est quoi ?|Oh ! {topic} ! // {topic}, tu dis ? Raconte-moi tout.|Attends, {topic} ? Il m’en faut un pour ma chambre.
                TOPIC_OLD = {topic} !|Encore {topic} ! // Ah, {topic} ! C’est notre truc.|Tu sais que j’ai rêvé de ça ? {topic}, partout.|On en revient toujours là : {topic}.
                ASK = Dis, {topic} ?|{topic}, aujourd’hui ? // Et {topic}, ça donne quoi en ce moment ?|J’ai une question sur {topic} : c’est mou ou c’est dur ?
                TRICK_NO = Sais pas.|Pas encore. // Je ne sais pas encore faire ça. Si tu me vois essayer, encourage-moi !
                PRAISED = Hihi !|Oui, moi ! // Arrête, je vais devenir insupportable.|Dis-le encore ?
                UNKNOWN = Hein ?|Oh ? // Je n’ai pas tout compris, mais j’aime ta voix.|Hmm. Je vais y réfléchir sur le tapis.|Continue, je t’écoute.
                HUNGRY = Faim !|Goûter ? // Mon ventre fait des phrases.|Un petit goûter ? Juste une idée.
                CARRIED = Haut !|Oh oh ! // Hé ! Préviens, la prochaine fois.|C’est haut, ici. C’est très haut.|Doucement, je suis fragile. Enfin, un peu.
                HELD = Bien, là.|Chaud. // On est bien, dans ta main.|Je pourrais vivre ici.|Ne me repose pas tout de suite.
                DIZZY = Tourne…|Ouh là. // Je vois trois toi. Ils sont tous sympas.|La chambre tourne. Dis-lui d’arrêter.|Encore ? Non. Si. Non.
                SLIDE = Ça glisse !|Hééé ! // Qui a penché ma chambre ?|Je maîtrise. Je ne maîtrise rien.|Le sol se moque de moi.
                GIFT = Pour toi !|Tiens ! // Tiens, c’est pour toi. Je l’ai trouvé en chemin.|J’ai gardé ça pour toi.|Regarde. Le plus beau du monde.
                TAKEN = À toi !|Oui ! // Prends-en soin. C’est une pièce rare.|Je savais que ça te plairait.
                KEPT = Plus tard. // Pas grave, je te le garde.|Je le mets de côté pour toi.
                BRING = Balle ?|On joue ? // La balle s’ennuyait. Moi aussi, un peu.|Une petite partie ? Je te laisse commencer.
                GLASS = Toc toc !|Toi ! // Toc toc. Il y a quelqu’un ?|Je te vois. Tu me vois ?|C’est grand, chez toi.
                FIVE = Tope là !|Là ! // Tope là !|Allez, dans la patte.
                CLAP = Paf !|Oui ! // Ça, c’est de l’équipe.|Aïe. Encore.
                SALUTE = Notre truc ? // Tu te souviens de notre salut ?|Attends. D’abord, notre salut.
                SALUTED = Notre truc ! // Personne d’autre ne le connaît.|Parfait. Digne de nous.|C’est bien toi.
                LEARNING = Montre ! // Montre-moi. Je retiens tout. Enfin, presque.
                LEARNED = Je sais ! // C’est noté. Rien qu’à nous.
                DRAW = On dessine ?|Crayon ! // J’ai trouvé un crayon. Tu commences ?|On fait un dessin à deux ? Je tiens la feuille.
                DRAWN = Voilà !|À toi ! // Voilà. C’est beaucoup mieux.|Je sentais qu’il manquait ça.|À toi. Ne regarde pas trop le mien.
                FRAMED = Au mur ! // On l’accroche. Les musées vont être jaloux.|Notre plus beau. Jusqu’au prochain.
                DEAR = Toi, c’est {dear} ! // Je t’ai trouvé un petit nom : {dear}. Ça te va bien.|J’ai réfléchi. Pour moi, tu es {dear}.
                NICKED = {name} ? Moi ! // {name} ? Ça me plaît.|{name}. Je m’entraîne à me retourner.
                RECALL = Tu te souviens ? // Je repensais à un truc. Tu te souviens ?|J’ai rouvert notre boîte à souvenirs. Regarde.
                SHOW = Regarde !|J’y arrive ! // Attends, regarde ce que je sais faire !|J’ai répété. On y va ?
                SOLO = J’ai dessiné !|Pour toi ! // J’ai dessiné ça sans toi. Regarde au mur.|J’avais du temps et un crayon. C’est au mur.
                OPINION = {topic} ? J’aime !|{topic}, c’est grand. // J’ai réfléchi à un sujet : {topic}. Je suis pour.|{topic}, ça mérite plus de respect.|J’ai un avis sur un sujet : {topic}. Il est long.
                LINK = {topic} et {b} : pareil ! // {topic} et {b}, au fond, c’est la même chose.|Et si on mélangeait {topic} et {b} ?
                STORY = Une fois… {b}. Fin. // Il était une fois {b}. Personne ne savait pourquoi. Fin.|J’ai une histoire. Au début, il y a {b}. À la fin aussi, mais en plus grand.
                FRIEND = {friend} !|On revoit {friend} ? // Je pensais à {friend}. On se revoit quand ?|{friend} fait ça mieux que moi. Enfin, presque.
                BED = Dodo ?|Sommeil… // Je crois que mes yeux ferment tout seuls. Tu me portes au lit ?|J’ai mon oreiller. Il manque juste le lit, et toi.
                TUCKED = Doudou…|Lumière ? // On est bien, là. Tu éteins la lumière ?|Borde aussi mes pattes. Et la lumière, s’il te plaît.
                DARK = Nuit… // Bonne nuit. À demain.|Bonne nuit. Je te garde une place dans mon rêve.
                DREAM = Rêvé ! {a} ! Et {b} ! // J’ai fait un rêve. Il y avait {a}. Et {b}. Et ça discutait.|Cette nuit, {a} est venu me voir avec {b}. J’ai trouvé ça normal.
                GREW = J’ai grandi !|Je suis grand ! // Tu as vu ? J’ai changé.|Je me sens différent. En mieux.
                SPRING = Des fleurs !|Printemps ! // C’est le printemps. Ça sent la terre et les bonnes idées.|Tu as vu l’arbre ? Il s’est fait beau.
                SUMMER = Chaud !|L’été ! // C’est l’été. Je vais fondre, mais lentement.|L’été est là. Les journées durent exprès.
                AUTUMN = Des feuilles !|L’automne ! // C’est l’automne. L’arbre perd ses feuilles, il ne s’inquiète pas.|Dehors, tout est devenu orange. J’approuve.
                WINTER = Tout blanc !|L’hiver ! // C’est l’hiver. Viens, on regarde par la fenêtre.|Il fait froid dehors. Heureusement, on est dedans.
                NEWYEAR = Bonne année ! // Bonne année ! J’ai pris une résolution : rester ici.|Une année toute neuve. On la commence ensemble ?
                PARTY = Gâteau !|Ma fête ! // C’est ma fête ! Tu souffles les bougies avec moi ?|Un gâteau. Avec du feu dessus. Pour moi !
                WISH = Un vœu !|Miam ! // J’ai fait un vœu. Il est déjà assis à côté de moi.|Mon vœu est secret. Il y a du gâteau dedans.
                RIPE = Au jardin ! Viens !|C’est mûr ! // Viens au jardin, il y a quelque chose de mûr.|Le jardin a une surprise pour toi.
                GARDEN = Dehors !|De la terre ! // J’aime bien ici. Ça sent vrai.|On plante quoi, aujourd’hui ?|J’ai parlé aux graines. Elles réfléchissent.
                PICKED = Miam !|C’est nous ! // C’est nous qui l’avons fait pousser. Ça se goûte.|Tout frais. Avec un peu de terre, comme j’aime.
                SMELLED = Ça sent bon !|Joli ! // Je vais la faire sécher sous l’étagère.|Elle sent le soleil. Je la garde.
                """,
            ),
            Lang.EN to table(
                """
                BIRTH = Hello! // Hello!
                HELLO = You!|Hi hi!|You again! // There you are!|I was just thinking about you.|Hi! I found a thing.|Perfect timing.
                MISSED = You! You!|Finally! // You’re here! I have so much to tell you.|I saved your spot.|Oh! I missed your face.
                WAITED = I knew it!|Right on time! // I knew you’d come around now.|Right on time. I was waiting.|I heard your footsteps. I think.
                MORNING = Morning!|Slept good! // Good morning! I dreamed about a giant potato.|Sleep well? I slept like a pebble.|The sun started without us.
                EVENING = Almost night.|The moon! // The day’s nearly over. How was it?|Almost star time.
                SLEEPING = Zzz…|Mmh… // Zzz… not the potato…|Mmh… five minutes…
                YUM = Good!|Yum! // Thanks, that’s good.|Yum. You’re a fine cook.|I like this one.
                FAVORITE = More!|So good! // That’s my favorite! How did you know?|Oh wow. Again?|I could eat this in my sleep.
                YUCK = Yuck.|Weird. // That’s… interesting.|I’ll say it’s the thought that counts.|My belly voted no.
                FULL = Full!|Round belly. // No room left. Really.|One more bite and I’ll roll.
                GAME = Ball!|Mine!|I won! // Got it!|You did that on purpose.|Rematch!
                WHIM = You saw?|Look! // Did you see that?|I just made that up.|Well? Well?
                PROUD = I can do it!|Yay me! // Wait… I can do it! Ask me anytime.|That’s it, that’s my act now.
                LOVED = More…|Soft.|There, there! // There, exactly there.|Your hand is warm.|I’m never moving again.
                HOW = Good! You?|Happy! // Good, now that you’re here. And you?|I’ve had worse. A Tuesday. And you?
                NAME = {name}! // I’m {name}. The only one like me.
                COMFORT = Oh. I’ll stay.|Come here. // Oh. Want to just sit here, no talking?|That’s rough. I’m staying with you.|You’re allowed to feel like that. I’m right here.
                JOY = Yay!|Go you! // Tell me! I want every detail.|I knew it. I’m doing a dance.
                LATER = Okay.|Later. // No worries. I’ll keep the ball warm.|Okay. Let’s take it easy.
                GOODNIGHT = Sleepy.|Night! // Good night. I’ll watch the room.|Sleep well. We’ll trade dreams tomorrow.
                THANKS = Welcome!|Hehe. // You’re welcome. I’m very useful.|Anytime.
                YES = Yes!|Okay! // Perfect.|I knew it.
                NO = Oh. Okay.|Okay. // Okay, no problem.|Noted.
                SCOLDED = Oh.|Sorry? // Ouch. Truce?|Sounds like you’ve had a bad day.
                BYE = See you!|Come back! // See you later. I’ll guard the rug.|Go! I’ll tell you everything.
                STAY = With you.|Here. // This is nice.|Doing nothing is my specialty.
                HELP = Pets. Ball. Snack. // You can pet me, throw the ball, feed me or tell me about your day. If I do something funny, pet me right after: I’ll remember.
                TOPIC_NEW = {topic}? What’s that?|Oh! {topic}! // {topic}, you say? Tell me everything.|Wait, {topic}? I need some of that for my room.
                TOPIC_OLD = {topic}!|{topic} again! // Ah, {topic}! That’s our thing.|You know I dreamed about it? {topic}, everywhere.|It always comes back to {topic}.
                ASK = So, {topic}?|{topic} today? // So how’s it going with {topic} lately?|A question about {topic}: is it soft or hard?
                TRICK_NO = Don’t know.|Not yet. // I can’t do that yet. If you see me trying, cheer me on!
                PRAISED = Hehe!|Yes, me! // Stop, I’ll become unbearable.|Say it again?
                UNKNOWN = Huh?|Oh? // I didn’t get all of it, but I like your voice.|Hmm. I’ll think about it on the rug.|Go on, I’m listening.
                HUNGRY = Hungry!|Snack? // My belly is making speeches.|A little snack? Just an idea.
                CARRIED = High!|Uh oh! // Hey! Warn me next time.|It’s high up here. Very high.|Careful, I’m fragile. Well, a bit.
                HELD = Nice here.|Warm. // It’s nice in your hand.|I could live here.|Don’t put me down just yet.
                DIZZY = Spinning…|Whoa. // I see three of you. They’re all nice.|The room is spinning. Tell it to stop.|Again? No. Yes. No.
                SLIDE = Slippy!|Heyyy! // Who tilted my room?|I’m in control. I’m not in control.|The floor is making fun of me.
                GIFT = For you!|Here! // Here, this is for you. I found it on the way.|I saved this for you.|Look. The best one in the world.
                TAKEN = Yours!|Yes! // Take care of it. It’s a rare piece.|I knew you’d like it.
                KEPT = Later. // No worries, I’ll keep it for you.|I’m putting it aside for you.
                BRING = Ball?|Play? // The ball was bored. So was I, a little.|Quick game? You start.
                GLASS = Knock knock!|You! // Knock knock. Anyone there?|I can see you. Can you see me?|It’s big, where you live.
                FIVE = High five!|Here! // High five!|Come on, right on the paw.
                CLAP = Smack!|Yes! // Now that’s teamwork.|Ouch. Again.
                SALUTE = Our thing? // Do you remember our handshake?|Wait. Our handshake first.
                SALUTED = Our thing! // Nobody else knows it.|Perfect. Worthy of us.|It really is you.
                LEARNING = Show me! // Show me. I remember everything. Well, almost.
                LEARNED = Got it! // Noted. Just between us.
                DRAW = Draw?|Pencil! // I found a pencil. You start?|Shall we draw together? I’ll hold the paper.
                DRAWN = There!|Your turn! // There. Much better.|I felt it was missing something.|Your turn. Don’t look at mine too closely.
                FRAMED = On the wall! // Let’s hang it. Museums will be jealous.|Our best one. Until the next.
                DEAR = You’re {dear}! // I found a nickname for you: {dear}. It suits you.|I thought about it. To me, you’re {dear}.
                NICKED = {name}? Me! // {name}? I like it.|{name}. I’m practicing turning around.
                RECALL = Remember? // I was thinking about something. Remember?|I opened our memory box. Look.
                SHOW = Look!|I can do it! // Wait, look what I can do!|I’ve been practising. Ready?
                SOLO = I drew!|For you! // I drew this without you. Look at the wall.|I had time and a pencil. It’s on the wall.
                OPINION = {topic}? Yes!|{topic}, so big. // I’ve been thinking about {topic}. I’m in favour.|I feel like {topic} deserves more respect.|I have an opinion about {topic}. It’s a long one.
                LINK = {topic} and {b}: same! // {topic} and {b}: deep down, same thing.|What if we mixed {topic} with {b}?
                STORY = Once… {b}. The end. // Once upon a time there was {b}. Nobody knew why. The end.|I have a story. It starts with {b}. It ends with {b} too, but bigger.
                FRIEND = {friend}!|See {friend} again? // I was thinking about {friend}. When do we meet again?|{friend} does it better than me. Well, almost.
                BED = Bed?|Sleepy… // My eyes are closing by themselves. Will you carry me to bed?|I have my pillow. Only the bed is missing, and you.
                TUCKED = Cosy…|Light? // This is nice. Will you turn off the light?|Tuck in my paws too. And the light, please.
                DARK = Night… // Good night. See you tomorrow.|Good night. I’ll save you a spot in my dream.
                DREAM = Dream! {a}! And {b}! // I had a dream. There was {a}. And {b}. They were chatting.|Last night I dreamt of {a} and {b}. It felt normal.
                GREW = I grew!|I’m big! // Did you see? I’ve changed.|I feel different. In a good way.
                SPRING = Flowers!|Spring! // It’s spring. It smells like soil and good ideas.|Did you see the tree? It dressed up.
                SUMMER = Hot!|Summer! // It’s summer. I’m going to melt, but slowly.|Summer’s here. The days are long on purpose.
                AUTUMN = Leaves!|It’s fall! // It’s fall. The tree is losing its leaves and doesn’t mind at all.|Everything turned orange outside. I approve.
                WINTER = All white!|Winter! // It’s winter. Come look out the window with me.|It’s cold out there. Good thing we’re in here.
                NEWYEAR = Happy new year! // Happy new year! I made a resolution: stay right here.|A brand new year. Shall we start it together?
                PARTY = Cake!|My party! // It’s my party! Will you blow out the candles with me?|A cake. With fire on it. For me!
                WISH = A wish!|Yum! // I made a wish. It’s already sitting next to me.|My wish is a secret. There’s cake in it.
                RIPE = Garden! Come!|It’s ripe! // Come to the garden, something’s ripe.|The garden has a surprise for you.
                GARDEN = Outside!|Dirt! // I like it here. It smells real.|What are we planting today?|I talked to the seeds. They’re thinking about it.
                PICKED = Yum!|We did it! // We grew this ourselves. You can taste it.|So fresh. With a bit of dirt, just how I like it.
                SMELLED = Smells good!|Pretty! // I’m going to dry it under the shelf.|It smells like sunshine. I’m keeping it.
                """,
            ),
            Lang.ES to table(
                """
                BIRTH = ¡Hola! // ¡Hola!
                HELLO = ¡Tú!|¡Hola, hola!|¡Otra vez tú! // ¡Aquí estás!|Justo pensaba en ti.|¡Hola! Encontré algo.|Llegas en buen momento.
                MISSED = ¡Tú! ¡Tú!|¡Por fin! // ¡Llegaste! Tengo mucho que contarte.|Te guardé tu lugar.|¡Oh! Extrañaba tu cara.
                WAITED = ¡Lo sabía!|¡Justo a tiempo! // Sabía que vendrías a esta hora.|Justo a tiempo. Te esperaba.|Oí tus pasos. Bueno, creo.
                MORNING = ¡Buen día!|¡Dormí bien! // ¡Buenos días! Soñé con una papa gigante.|¿Dormiste bien? Yo, como piedra.|El sol empezó sin nosotros.
                EVENING = Casi noche.|¡La luna! // Ya casi se acaba el día. ¿Qué tal estuvo?|Pronto será hora de estrellas.
                SLEEPING = Zzz…|Mmm… // Zzz… la papa no…|Mmm… cinco minutos…
                YUM = ¡Rico!|¡Ñam! // Gracias, está rico.|Ñam. Cocinas bien.|Este me gusta.
                FAVORITE = ¡Más!|¡Qué rico! // ¡Es mi favorito! ¿Cómo sabías?|Uy. ¿Otra vez?|Podría comer esto en sueños.
                YUCK = Guácala.|Raro. // Es… interesante.|Digamos que la intención es lo que cuenta.|Mi panza votó que no.
                FULL = ¡Lleno!|Panza redonda. // Ya no cabe nada. En serio.|Un bocado más y ruedo.
                GAME = ¡Pelota!|¡Mía!|¡Gané! // ¡La tengo!|Eso lo hiciste a propósito.|¡Revancha!
                WHIM = ¿Viste?|¡Mira! // ¿Viste eso?|Eso lo acabo de inventar.|¿Y? ¿Y?
                PROUD = ¡Ya sé!|¡Bravo, yo! // Espera… ¡ya me sale! Pídemelo cuando quieras.|Listo, ese es mi número.
                LOVED = Más…|Suave.|¡Ahí, ahí! // Ahí, justo ahí.|Tienes la mano calientita.|No me muevo nunca más.
                HOW = ¡Bien! ¿Y tú?|¡Feliz! // Bien, ahora que estás aquí. ¿Y tú?|He tenido días peores. Un martes. ¿Y tú?
                NAME = ¡{name}! // Soy {name}. No hay nadie igual.
                COMFORT = Oh. Me quedo.|Ven aquí. // Oh. ¿Nos quedamos aquí, sin decir nada?|Qué feo. Me quedo contigo.|Está bien sentirse así. Aquí estoy.
                JOY = ¡Yupi!|¡Bravo, tú! // ¡Cuéntame! Quiero todos los detalles.|Lo sabía. Voy a bailar.
                LATER = Bueno.|Luego. // No pasa nada. Te guardo la pelota.|Está bien. Nos quedamos tranquilos.
                GOODNIGHT = A dormir.|¡Noche! // Buenas noches. Yo cuido el cuarto.|Que descanses. Mañana nos contamos los sueños.
                THANKS = ¡De nada!|Jiji. // De nada. Soy muy útil.|Cuando quieras.
                YES = ¡Sí!|¡Dale! // Perfecto.|Lo sabía.
                NO = Bueno.|Está bien. // Está bien, no hay problema.|Entendido, lo anoto.
                SCOLDED = Oh.|¿Perdón? // Ay. ¿Hacemos las paces?|Parece que tuviste un mal día.
                BYE = ¡Nos vemos!|¡Vuelve! // Hasta luego. Yo vigilo la alfombra.|¡Ve! Luego te cuento.
                STAY = Contigo.|Aquí. // Qué bien se está aquí.|No hacer nada es mi especialidad.
                HELP = Mimos. Pelota. Comida. // Puedes acariciarme, lanzarme la pelota, darme de comer o contarme tu día. Si hago algo chistoso, acaríciame enseguida: me voy a acordar.
                TOPIC_NEW = ¿{topic}? ¿Qué es?|¡Oh! ¡{topic}! // ¿{topic}, dices? Cuéntame todo.|Espera, ¿{topic}? Necesito algo así en mi cuarto.
                TOPIC_OLD = ¡{topic}!|¡Otra vez {topic}! // ¡Ah, {topic}! Es lo nuestro.|¿Sabes que soñé con eso? {topic}, por todos lados.|Siempre volvemos a lo mismo: {topic}.
                ASK = Oye, ¿{topic}?|¿{topic}, hoy? // Y {topic}, ¿cómo va últimamente?|Una pregunta sobre {topic}: ¿es blando o duro?
                TRICK_NO = No sé.|Todavía no. // Todavía no sé hacer eso. Si me ves intentarlo, ¡anímame!
                PRAISED = ¡Jiji!|¡Sí, yo! // Ya, que me voy a poner insoportable.|¿Me lo repites?
                UNKNOWN = ¿Eh?|¿Oh? // No entendí todo, pero me gusta tu voz.|Mmm. Lo voy a pensar en la alfombra.|Sigue, te escucho.
                HUNGRY = ¡Hambre!|¿Merienda? // Mi panza está dando discursos.|¿Algo de comer? Es solo una idea.
                CARRIED = ¡Alto!|¡Oh, oh! // ¡Oye! Avísame la próxima vez.|Qué alto está esto. Muy alto.|Con cuidado, soy frágil. Bueno, un poco.
                HELD = Aquí, bien.|Calientito. // Qué bien se está en tu mano.|Podría vivir aquí.|No me bajes todavía.
                DIZZY = Da vueltas…|Uy. // Veo tres como tú. Todos me caen bien.|El cuarto da vueltas. Dile que pare.|¿Otra vez? No. Sí. No.
                SLIDE = ¡Resbala!|¡Eeeh! // ¿Quién inclinó mi cuarto?|Tengo el control. No tengo el control.|El piso se burla de mí.
                GIFT = ¡Para ti!|¡Toma! // Toma, es para ti. Lo encontré en el camino.|Te guardé esto.|Mira. Lo más bonito del mundo.
                TAKEN = ¡Tuyo!|¡Sí! // Cuídalo. Es una pieza única.|Sabía que te iba a gustar.
                KEPT = Luego. // No importa, te lo guardo.|Lo aparto para ti.
                BRING = ¿Pelota?|¿Jugamos? // La pelota se aburría. Yo también, un poco.|¿Un partidito? Empieza tú.
                GLASS = ¡Toc toc!|¡Tú! // Toc toc. ¿Hay alguien?|Te veo. ¿Tú me ves?|Qué grande es tu mundo.
                FIVE = ¡Choca!|¡Aquí! // ¡Choca esos cinco!|Dale, en la patita.
                CLAP = ¡Paf!|¡Sí! // Eso es trabajo en equipo.|Ay. Otra vez.
                SALUTE = ¿Lo nuestro? // ¿Te acuerdas de nuestro saludo?|Espera. Primero, nuestro saludo.
                SALUTED = ¡Lo nuestro! // Nadie más lo conoce.|Perfecto. Digno de nosotros.|Sí eres tú.
                LEARNING = ¡A ver! // Enséñame. Me acuerdo de todo. Bueno, casi.
                LEARNED = ¡Ya sé! // Anotado. Solo entre nosotros.
                DRAW = ¿Dibujamos?|¡Lápiz! // Encontré un lápiz. ¿Empiezas tú?|¿Hacemos un dibujo juntos? Yo sostengo la hoja.
                DRAWN = ¡Listo!|¡Te toca! // Listo. Mucho mejor.|Sentía que faltaba esto.|Te toca. No mires mucho el mío.
                FRAMED = ¡A la pared! // Lo colgamos. Los museos se van a poner celosos.|El más bonito. Hasta el próximo.
                DEAR = ¡Tú eres {dear}! // Te encontré un apodo: {dear}. Te queda bien.|Lo pensé. Para mí, eres {dear}.
                NICKED = ¿{name}? ¡Yo! // ¿{name}? Me gusta.|{name}. Estoy practicando para voltear.
                RECALL = ¿Te acuerdas? // Pensaba en algo. ¿Te acuerdas?|Abrí nuestra caja de recuerdos. Mira.
                SHOW = ¡Mira!|¡Ya me sale! // ¡Espera, mira lo que sé hacer!|Estuve practicando. ¿Empiezo?
                SOLO = ¡Dibujé!|¡Para ti! // Dibujé esto sin ti. Mira la pared.|Tenía tiempo y un lápiz. Está en la pared.
                OPINION = ¿{topic}? ¡Sí!|{topic}, qué grande. // Estuve pensando en un tema: {topic}. Estoy a favor.|{topic}: eso merece más respeto.|Tengo una opinión sobre un tema: {topic}. Es larga.
                LINK = {topic} y {b}: ¡igual! // {topic} y {b}, en el fondo, son lo mismo.|¿Y si mezclamos {topic} y {b}?
                STORY = Una vez… {b}. Fin. // Había una vez {b}. Nadie sabía por qué. Fin.|Tengo una historia. Al principio está {b}. Al final también, pero más grande.
                FRIEND = ¡{friend}!|¿Vemos a {friend}? // Pensaba en {friend}. ¿Cuándo nos vemos otra vez?|{friend} lo hace mejor que yo. Bueno, casi.
                BED = ¿Dormir?|Sueño… // Se me cierran los ojos solitos. ¿Me llevas a la cama?|Tengo mi almohada. Solo falta la cama, y tú.
                TUCKED = Rico…|¿La luz? // Qué bien se está aquí. ¿Apagas la luz?|Arropa también mis patitas. Y la luz, por favor.
                DARK = Noche… // Buenas noches. Hasta mañana.|Buenas noches. Te guardo un lugar en mi sueño.
                DREAM = ¡Soñé! ¡{a}! ¡Y {b}! // Tuve un sueño. Estaban {a} y {b}. Y conversaban.|Anoche soñé con dos cosas: {a} y {b}. Me pareció normal.
                GREW = ¡Crecí!|¡Ya soy grande! // ¿Viste? Cambié.|Me siento diferente. Para bien.
                SPRING = ¡Flores!|¡Primavera! // Llegó la primavera. Huele a tierra y a buenas ideas.|¿Viste el árbol? Se puso guapo.
                SUMMER = ¡Calor!|¡Verano! // Llegó el verano. Me voy a derretir, pero despacio.|Ya es verano. Los días duran más a propósito.
                AUTUMN = ¡Hojas!|¡Otoño! // Llegó el otoño. El árbol pierde sus hojas y no se preocupa.|Afuera todo se puso naranja. Lo apruebo.
                WINTER = ¡Todo blanco!|¡Invierno! // Llegó el invierno. Ven, vamos a mirar por la ventana.|Hace frío afuera. Por suerte estamos adentro.
                NEWYEAR = ¡Feliz año! // ¡Feliz año! Tengo un propósito: quedarme aquí.|Un año nuevecito. ¿Lo empezamos juntos?
                PARTY = ¡Pastel!|¡Mi fiesta! // ¡Es mi fiesta! ¿Soplas las velas conmigo?|Un pastel. Con fuego encima. ¡Para mí!
                WISH = ¡Un deseo!|¡Ñam! // Pedí un deseo. Ya está sentado a mi lado.|Mi deseo es secreto. Tiene pastel adentro.
                RIPE = ¡Al jardín! ¡Ven!|¡Ya está! // Ven al jardín, ya hay algo maduro.|El jardín te tiene una sorpresa.
                GARDEN = ¡Afuera!|¡Tierra! // Me gusta estar aquí. Huele a verdad.|¿Qué plantamos hoy?|Les hablé a las semillas. Lo están pensando.
                PICKED = ¡Ñam!|¡Fuimos nosotros! // Lo cultivamos nosotros. Se nota en el sabor.|Fresquito. Con un poco de tierra, como me gusta.
                SMELLED = ¡Huele rico!|¡Qué bonita! // La voy a secar debajo de la repisa.|Huele a sol. Me la quedo.
                """,
            ),
        )
    }
}
