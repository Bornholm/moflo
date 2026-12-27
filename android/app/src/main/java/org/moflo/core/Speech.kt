package org.moflo.core

/** Ce que la créature veut dire. Les mots changent avec la langue, l'âge et le caractère. */
enum class Say {
    BIRTH, HELLO, MISSED, WAITED, MORNING, EVENING, SLEEPING, YUM, FAVORITE, YUCK, FULL, GAME, WHIM, PROUD, LOVED,
    HOW, NAME, COMFORT, JOY, LATER, GOODNIGHT, THANKS, YES, NO, SCOLDED, BYE, STAY, HELP, TOPIC_NEW, TOPIC_OLD, ASK, TRICK_NO, PRAISED, UNKNOWN, HUNGRY,
    CARRIED, HELD, DIZZY, SLIDE, GIFT, TAKEN, KEPT, BRING, GLASS, FIVE, CLAP, SALUTE, SALUTED, LEARNING, LEARNED,
    DRAW, DRAWN, FRAMED, DEAR, NICKED, RECALL,
}

/** Une question que la créature pose, et ce qu'elle attend. */
data class Line(val text: String, val offer: Offer = Offer.NONE)

/**
 * Les phrases. Un bébé ne parle pas encore : il babille avec les syllabes de
 * son nom. Enfant, il dit deux ou trois mots. Adulte, des phrases.
 */
class Speech(private val lang: Lang) {
    private var last = ""

    fun line(say: Say, life: Life, topic: Topic? = null, random: Double = Math.random()): Line {
        if (life.stage == Stage.BABY) return Line(babble(life.sheet, say, random))
        val all = book.getValue(lang).getValue(say)
        val (kid, grown) = all.split("//").let { it[0] to it.getOrElse(1) { _ -> it[0] } }
        val pool = (if (life.stage == Stage.KID) kid else grown).split('|').map { it.trim() }
        // Jamais deux fois de suite la même.
        val free = pool.filter { it != last }.ifEmpty { pool }
        var text = free[(random * free.size).toInt().coerceIn(0, free.size - 1)]
        last = text
        text = text.replace("{name}", life.called).replace("{dear}", dear(life.dear.coerceAtLeast(0))).replace("{topic}", topic?.let { name(it) } ?: "").let { t -> val i = t.indexOfFirst { it.isLetter() }; if (i < 0) t else t.replaceRange(i, i + 1, t[i].uppercase()) }
        // Le petit nom qu'il t'a donné revient de temps en temps, pas à chaque phrase.
        if (life.dear >= 0 && say in CALLS && random * 53 % 1 < .35) text = t("${dear(life.dear)} ! $text", "${dear(life.dear)}! $text", "¡${dear(life.dear)}! $text")
        else if (life.stage == Stage.GROWN && say !in GRAVE && random * 97 % 1 < .3) text = habit(text, life.sheet.temper)
        return Line(text, when (say) { Say.HUNGRY -> Offer.FOOD; Say.ASK, Say.TOPIC_OLD -> Offer.TALK; Say.BRING -> Offer.PLAY; else -> Offer.NONE })
    }

    /** Un tic de langage selon le caractère. */
    private fun habit(t: String, temper: String) = when (lang) {
        Lang.FR -> when (temper) { "taquin" -> "$t Hihi."; "rêveur" -> "Hmm… $t"; "gourmand" -> "$t Miam."; "timide" -> "Euh… $t"; "curieux" -> "Oh ! $t"; else -> "Pff. $t" }
        Lang.EN -> when (temper) { "taquin" -> "$t Hehe."; "rêveur" -> "Hmm… $t"; "gourmand" -> "$t Yum."; "timide" -> "Um… $t"; "curieux" -> "Ooh! $t"; else -> "Pfft. $t" }
        Lang.ES -> when (temper) { "taquin" -> "$t Jiji."; "rêveur" -> "Mmm… $t"; "gourmand" -> "$t Ñam."; "timide" -> "Eh… $t"; "curieux" -> "¡Oh! $t"; else -> "Bah. $t" }
    }

    private fun babble(s: Sheet, say: Say, random: Double): String {
        val a = s.name.take(2).lowercase(); val b = s.name.drop(2).take(2).lowercase()
        val end = when (say) { Say.HOW, Say.ASK, Say.UNKNOWN, Say.WHIM, Say.HUNGRY, Say.NAME, Say.BRING, Say.SALUTE -> " ?"; Say.SLEEPING, Say.COMFORT, Say.GOODNIGHT, Say.STAY, Say.HELD, Say.DIZZY -> "…"; else -> " !" }
        val r = Rng((random * 1e6).toInt())
        val w = List(1 + r.int(2)) { List(1 + r.int(3)) { if (r.next() < .6) a else b }.joinToString("") }.joinToString(" ")
        val t = if (lang == Lang.FR) w + end else w + end.trim()
        return t.replaceFirstChar { it.uppercase() }
    }

    fun name(t: Topic) = topics.getValue(lang)[t.ordinal]
    fun name(t: Trick) = tricks.getValue(lang)[t.ordinal]
    fun name(f: Food) = foods.getValue(lang)[f.ordinal]
    fun name(g: Gift) = gifts.getValue(lang)[g.ordinal]
    fun name(z: Zone) = zones.getValue(lang)[z.ordinal]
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
            Event.STAGE -> if (m.arg == Stage.KID.name) t("A dit ses premiers mots.", "Said the first words.", "Dijo sus primeras palabras.") else t("A bien grandi.", "Is all grown up.", "Ya creció.")
        }
    }

    private fun t(fr: String, en: String, es: String) = when (lang) { Lang.FR -> fr; Lang.EN -> en; Lang.ES -> es }

    private companion object {
        /** Jamais de tic de langage ici : on ne plaisante pas avec la tristesse de quelqu'un. */
        val GRAVE = setOf(Say.COMFORT, Say.SCOLDED, Say.SLEEPING, Say.HELP, Say.NAME, Say.GOODNIGHT, Say.HELD)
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
        // Des mots qui vont à tout le monde.
        val dears = mapOf(
            Lang.FR to row("Capitaine|Biscuit|Comète|Bulle|Pépite|Étincelle|Nuage|Noisette"),
            Lang.EN to row("Captain|Biscuit|Comet|Bubble|Nugget|Sparky|Cloud|Peanut"),
            Lang.ES to row("Capi|Galletita|Cometa|Burbuja|Pepita|Chispa|Nube|Avellana"),
        )
        val zones = mapOf(Lang.FR to row("sur la tête|sur la joue|sur le ventre|dans le dos"), Lang.EN to row("on the head|on the cheek|on the belly|on the back"), Lang.ES to row("en la cabeza|en la mejilla|en la pancita|en la espalda"))
        val tempers = mapOf(Lang.FR to row("taquin|rêveur|gourmand|timide|curieux|grognon"), Lang.EN to row("a bit of a tease|a dreamer|always hungry|shy|curious|grumpy"), Lang.ES to row("de broma fácil|de cabeza en las nubes|de buen diente|de carácter tímido|de naturaleza curiosa|de mal genio"))
        val doing = mapOf(
            Lang.FR to row("Dort|Fait une sieste|Se promène|Regarde par la fenêtre|Chante|Danse|Joue à la balle|Étudie un truc|S’étire|Guette ton arrivée|A un petit creux|Dessine"),
            Lang.EN to row("Sleeping|Taking a nap|Wandering around|Looking out the window|Singing|Dancing|Playing ball|Studying a thing|Stretching|Watching for you|Feeling peckish|Drawing"),
            Lang.ES to row("Duerme|Toma una siesta|Pasea|Mira por la ventana|Canta|Baila|Juega con la pelota|Estudia algo|Se estira|Está esperándote|Tiene hambre|Dibuja"),
        )
        val did = mapOf(
            Lang.FR to "A bien dormi.;A fait une sieste.|S’est réveillé, puis rendormi.;A fait le tour de la chambre.;A regardé un pigeon. Longtemps.|A compté les nuages.|A vu passer un chat.;A chanté pour personne.|A inventé un refrain.;A dansé tout seul.|A répété une danse secrète.;A perdu contre la balle.|A battu la balle. De peu.;A étudié un objet mystérieux.;S’est étiré.;T’attendait déjà.;A cherché des miettes.;A dessiné un rond. Très bien, le rond.|A dessiné sur le tapis.".split(';'),
            Lang.EN to "Slept well.;Took a nap.|Woke up, then went back to sleep.;Did a lap of the room.;Watched a pigeon. For a long time.|Counted the clouds.|Saw a cat go by.;Sang to nobody.|Made up a chorus.;Danced alone.|Rehearsed a secret dance.;Lost against the ball.|Beat the ball. Barely.;Studied a mysterious object.;Stretched.;Was already waiting for you.;Looked for crumbs.;Drew a circle. A very good circle.|Drew on the rug.".split(';'),
            Lang.ES to "Durmió bien.;Tomó una siesta.|Despertó y se volvió a dormir.;Dio una vuelta por el cuarto.;Miró una paloma. Mucho rato.|Contó las nubes.|Vio pasar un gato.;Cantó para nadie.|Inventó un estribillo.;Bailó sin compañía.|Ensayó un baile secreto.;Perdió contra la pelota.|Le ganó a la pelota. Por poco.;Estudió un objeto misterioso.;Se estiró.;Ya te esperaba.;Buscó migajas.;Dibujó un círculo. Muy buen círculo.|Dibujó en la alfombra.".split(';'),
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
                """,
            ),
        )
    }
}
