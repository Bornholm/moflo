package org.moflo.core

import java.text.Normalizer

enum class Lang { FR, EN, ES }

enum class Intent { HELLO, BYE, NIGHT, FEED, PLAY, CUDDLE, LATER, YES, NO, STAY, HOW, PRAISE, SCOLD, LOVE, THANKS, SAD, HAPPY, NAME, TRICK, HELP, TOPIC, UNKNOWN }

data class Understood(val intent: Intent, val topics: List<Topic> = emptyList(), val trick: Trick? = null, val distress: Boolean = false)

/** Ce que la créature vient de proposer : « plus tard » n'a de sens que par rapport à cela. */
enum class Offer { NONE, PLAY, FOOD, TALK }

/**
 * Comprendre une phrase par règles : des mots entiers, des débuts de mots
 * (« chant* ») et des suites de mots. Le résultat ne garde rien de la phrase.
 * Un modèle indecis pourra prendre la suite derrière la même fonction.
 */
object Understanding {
    fun normalize(text: String): String =
        " " + Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim() + " "

    fun read(text: String, lang: Lang, offer: Offer = Offer.NONE): Understood {
        val s = normalize(text)
        // La détresse se cherche dans les trois langues, et passe avant tout le reste.
        if (distress.any { s.has(it) }) return Understood(Intent.UNKNOWN, distress = true)
        val topics = lexicon.getValue(lang).filter { (_, words) -> words.any { s.has(it) } }.map { it.key }
        val trick = tricks.getValue(lang).entries.firstOrNull { e -> e.value.any { s.has(it) } }?.key
        val rules = intents.getValue(lang)
        fun says(i: Intent) = rules[i].orEmpty().any { s.has(it) }
        val intent = when {
            offer != Offer.NONE && says(Intent.LATER) -> Intent.LATER
            says(Intent.NIGHT) -> Intent.NIGHT
            // Un ordre bref (« tourne ! »), pas un récit (« j'ai dansé hier avec Léa »).
            trick != null && s.trim().split(' ').size <= 4 -> Intent.TRICK
            says(Intent.LATER) -> Intent.LATER
            else -> ORDER.firstOrNull(::says) ?: if (topics.isNotEmpty()) Intent.TOPIC else Intent.UNKNOWN
        }
        return Understood(intent, topics, trick.takeIf { intent == Intent.TRICK })
    }

    private fun String.has(p: String) = if (p.endsWith("*")) contains(" " + p.dropLast(1)) else contains(" $p ")

    private val ORDER = listOf(Intent.SAD, Intent.HELP, Intent.NAME, Intent.HOW, Intent.LOVE, Intent.CUDDLE, Intent.FEED, Intent.PLAY, Intent.STAY, Intent.SCOLD, Intent.PRAISE, Intent.HAPPY, Intent.THANKS, Intent.HELLO, Intent.BYE, Intent.NO, Intent.YES)

    private fun words(s: String) = s.split('|').map { it.trim() }

    private val distress = words(
        "suicid*|me tuer|envie de mourir|veux mourir|voudrais mourir|plus envie de vivre|plus vivre|en finir avec la vie|me faire du mal|me fais du mal|me scarif*|me mutil*|automutil*|" +
            "il me frappe|elle me frappe|me tape dessus|me touche alors que|m a viole*|m a force*|" +
            "kill myself|killing myself|want to die|wanna die|wish i was dead|wish i were dead|end my life|hurt myself|hurting myself|cut myself|cutting myself|self harm*|better off dead|hits me|raped me|touches me|" +
            "matarme|suicidarme|quiero morir*|quisiera morir*|no quiero vivir|no quiero seguir viviendo|acabar con mi vida|quitarme la vida|hacerme dano|me hago dano|me corto|cortarme|me pega|me golpea|me violo|me viola*|abusa de mi|abuso de mi",
    )

    private val intents = mapOf(
        Lang.FR to mapOf(
            Intent.HELLO to words("salut|coucou|bonjour|bonsoir|hello|hey|yo|wesh|re|kikou"),
            Intent.BYE to words("au revoir|a plus|a demain|a bientot|salut a|je file|je dois y aller|je m en vais|bye|ciao|tchao"),
            Intent.NIGHT to words("bonne nuit|dors bien|fais dodo|va dormir|je vais dormir|je vais me coucher|fais de beaux reves"),
            Intent.FEED to words("tu as faim|t as faim|manger|mange|gouter|miam|un biscuit|une croquette"),
            Intent.PLAY to words("on joue|jouer|tu joues|joue avec|une partie|la balle|le ballon|on s amuse"),
            Intent.CUDDLE to words("calin*|bisou*|caresse*|viens la|gratouille*|un hug"),
            Intent.LATER to words("plus tard|pas maintenant|pas ce soir|pas tout de suite|pas la|une autre fois|tout a l heure|apres|demain peut etre|j ai pas le temps|pas le temps"),
            Intent.YES to words("oui|ouais|ouai|ok|okay|d accord|carrement|grave|vas y|allez|yes|bien sur|volontiers"),
            Intent.NO to words("non|nan|nope|jamais|pas envie|surtout pas|arrete|stop"),
            Intent.STAY to words("on reste|reste avec moi|tu restes|on chille|chiller|tranquille|rien faire|se poser|on se pose"),
            Intent.HOW to words("ca va|tu vas bien|comment tu vas|comment vas tu|quoi de neuf|tu fais quoi|qu est ce que tu fais|bien dormi"),
            Intent.PRAISE to words("bravo|bien joue|trop fort|t es beau|t es belle|t es mignon*|tu es beau|tu es belle|tu es mignon*|trop mignon*|trop chou|trop cute|genial|super|t es le meilleur|t es la meilleure|gg"),
            Intent.SCOLD to words("mechant*|vilain*|t es nul|t es nulle|tu es nul|t es moche|tu es moche|t es bete|tu m enerves|tais toi|ta gueule|je te deteste"),
            Intent.LOVE to words("je t aime|je t adore|jtm|tu m as manque|tu me manques|tu me manquais"),
            Intent.THANKS to words("merci|thx"),
            Intent.SAD to words("je suis triste|triste|j ai pleure|je pleure|journee pourrie|journee horrible|sale journee|ca va pas|ca va mal|je me sens seul*|j ai le cafard|deprime*|je suis nul|je suis nulle|j ai peur|je stresse|stresse*|j en ai marre|ras le bol|fatigue*|creve*|epuise*|je me suis dispute*"),
            Intent.HAPPY to words("je suis content*|trop content*|trop bien|j ai reussi|j ai gagne|bonne journee|super journee|j ai eu une bonne note|je suis heureu*|youpi|yes"),
            Intent.NAME to words("comment tu t appelles|c est quoi ton nom|ton nom|t es qui|tu es qui|qui es tu"),
            Intent.HELP to words("aide|aide moi|comment on fait|tu sais faire quoi|qu est ce que tu sais faire|je comprends pas|je comprends rien"),
        ),
        Lang.EN to mapOf(
            Intent.HELLO to words("hi|hello|hey|heya|yo|good morning|good evening|sup|hiya"),
            Intent.BYE to words("bye|goodbye|see you|see ya|gotta go|got to go|have to go|later gator|cya"),
            Intent.NIGHT to words("good night|goodnight|night night|night|sleep well|sweet dreams|going to bed|go to sleep"),
            Intent.FEED to words("hungry|eat|snack|food|cookie|treat|yum"),
            Intent.PLAY to words("play|playing|wanna play|the ball|have fun"),
            Intent.CUDDLE to words("cuddle*|hug*|kiss*|pet you|come here|snuggle*"),
            Intent.LATER to words("later|not now|not tonight|not right now|another time|maybe tomorrow|in a bit|no time|busy"),
            Intent.YES to words("yes|yeah|yep|yup|ok|okay|sure|of course|let s go|absolutely|alright"),
            Intent.NO to words("no|nope|nah|never|don t want|stop|no way"),
            Intent.STAY to words("hang out|stay with me|stay here|chill|just sit|do nothing|keep me company"),
            Intent.HOW to words("how are you|how r u|how are u|what s up|whats up|what are you doing|you ok|sleep well"),
            Intent.PRAISE to words("good job|well done|good boy|good girl|so cute|you re cute|you are cute|cutie|awesome|amazing|you re the best|adorable|gg|nice one"),
            Intent.SCOLD to words("bad|you suck|you re ugly|you are ugly|stupid|shut up|i hate you|annoying|dumb"),
            Intent.LOVE to words("i love you|love you|love u|ily|i missed you|missed you|miss you"),
            Intent.THANKS to words("thanks|thank you|thx|ty"),
            Intent.SAD to words("i m sad|sad|i cried|crying|bad day|awful day|terrible day|rough day|horrible day|i feel alone|lonely|depressed|i m scared|scared|stressed|stress|fed up|tired|exhausted|not ok|not okay|we had a fight|i m useless|anxious"),
            Intent.HAPPY to words("i m happy|so happy|i won|we won|i did it|great day|good day|best day|i passed|good grade|yay|woohoo"),
            Intent.NAME to words("what s your name|your name|who are you"),
            Intent.HELP to words("help|help me|what can you do|how does this work|i don t understand|how do i"),
        ),
        Lang.ES to mapOf(
            Intent.HELLO to words("hola|holi|buenas|buenos dias|buenas tardes|que onda|hey|que hubo|quiubo"),
            Intent.BYE to words("adios|chao|chau|nos vemos|hasta luego|hasta manana|me tengo que ir|me voy|bye"),
            Intent.NIGHT to words("buenas noches|duerme bien|a dormir|dulces suenos|que descanses|me voy a dormir|ya duermete"),
            Intent.FEED to words("tienes hambre|hambre|comer|come|comida|galleta|merienda|botana|snack|antojo"),
            Intent.PLAY to words("jugamos|jugar|juega|juguemos|vamos a jugar|la pelota|el balon|una partida"),
            Intent.CUDDLE to words("abrazo*|abrazame|besito*|beso*|carino|carinito*|apapacho*|ven aca|ven aqui|mimos"),
            Intent.LATER to words("mas tarde|ahora no|ahorita no|hoy no|al rato|luego|otro dia|despues|manana quizas|no tengo tiempo|esta noche no"),
            Intent.YES to words("si|sip|claro|ok|okay|dale|sale|va|bueno|por supuesto|orale|simon|obvio"),
            Intent.NO to words("no|nop|nel|nunca|no quiero|para|basta|ya no"),
            Intent.STAY to words("nos quedamos|quedate conmigo|quedate|acompaname|aqui un ratito|sin hacer nada|relajarnos"),
            Intent.HOW to words("como estas|como te va|que haces|que tal|como andas|todo bien|dormiste bien"),
            Intent.PRAISE to words("bravo|bien hecho|muy bien|que lindo|que linda|que bonito|que bonita|eres lindo|eres linda|eres hermos*|que tierno|que tierna|genial|increible|eres el mejor|eres la mejor|gg|que padre|que chido"),
            Intent.SCOLD to words("malo|mala|eres feo|eres fea|tonto|tonta|callate|te odio|me caes mal|estupido|estupida"),
            Intent.LOVE to words("te quiero|te amo|te adoro|te extrane|te extrano|tqm"),
            Intent.THANKS to words("gracias"),
            Intent.SAD to words("estoy triste|triste|llore|estoy llorando|mal dia|dia horrible|pesimo dia|dia feo|me siento sol*|deprimid*|tengo miedo|estresad*|estres|estoy hart*|cansad*|agotad*|no estoy bien|me siento mal|me pelee|soy un inutil|ansios*"),
            Intent.HAPPY to words("estoy feliz|feliz|estoy content*|gane|ganamos|lo logre|buen dia hoy|que buen dia|saque buena nota|buena calificacion|yupi|aprobe"),
            Intent.NAME to words("como te llamas|cual es tu nombre|tu nombre|quien eres"),
            Intent.HELP to words("ayuda|ayudame|que sabes hacer|que puedes hacer|como funciona|no entiendo"),
        ),
    )

    private val tricks = mapOf(
        Lang.FR to mapOf(Trick.SPIN to words("tourne*|fais un tour|toupie"), Trick.JUMP to words("saute*|bondis"), Trick.WAVE to words("fais coucou|dis bonjour|la patte|donne la patte"), Trick.DANCE to words("danse|danse pour moi|fais une danse"), Trick.ROLL to words("roule*|roulade|galipette"), Trick.SING to words("chante*|une chanson")),
        Lang.EN to mapOf(Trick.SPIN to words("spin*|turn around|twirl"), Trick.JUMP to words("jump*|hop"), Trick.WAVE to words("wave|say hi|high five|paw"), Trick.DANCE to words("dance|dance for me"), Trick.ROLL to words("roll*|roll over"), Trick.SING to words("sing|sing a song")),
        Lang.ES to mapOf(Trick.SPIN to words("gira|da una vuelta|date vuelta|vueltita"), Trick.JUMP to words("salta|brinca"), Trick.WAVE to words("saluda|di hola|la patita|dame la pata"), Trick.DANCE to words("baila|un baile"), Trick.ROLL to words("rueda|ruedate|marometa|voltereta"), Trick.SING to words("canta|una cancion")),
    )

    private val lexicon: Map<Lang, Map<Topic, List<String>>> = mapOf(
        Lang.FR to mapOf(
            Topic.MUSIC to words("musique*|chanson*|concert*|guitare*|piano|batterie|rap|rock|album*|playlist*|chanteu*|kpop|k pop|groupe de musique"),
            Topic.SPORT to words("foot*|basket*|match*|sport*|entrainement*|tennis|rugby|hand|handball|judo|velo|courir|skate*|natation|equipe|muscu"),
            Topic.GAMES to words("jeu video|jeux video|minecraft|fortnite|roblox|console*|manette*|switch|playstation|xbox|gamer*|zelda|mario|pokemon*|stream*"),
            Topic.ANIMALS to words("chat|chats|chien*|chaton*|chiot*|lapin*|cheval|chevaux|oiseau*|hamster*|animal|animaux|poisson*|dinosaure*"),
            Topic.ART to words("dessin*|peinture*|peindre|croquis|crayon*|photo*|manga*|colori*|sculpture*"),
            Topic.SPACE to words("espace|etoile*|planete*|fusee*|lune|mars|astronaute*|galaxie*|astronomie|alien*"),
            Topic.FOOD to words("cuisine*|gateau*|pizza*|chocolat*|recette*|burger*|tacos|crepe*|patisserie*|glace|bonbon*"),
            Topic.SCHOOL to words("ecole|college|lycee|cours|devoir*|controle*|prof*|maths|classe|examen*|brevet|bac|interro*|revis*"),
            Topic.SCREEN to words("film*|serie*|netflix|cinema|anime*|episode*|acteur*|actrice*|tiktok*|youtube*|video*"),
            Topic.BOOKS to words("livre*|roman*|lire|lecture*|bd|bibliotheque|histoire a lire|webtoon*|poeme*"),
            Topic.NATURE to words("foret*|montagne*|plante*|fleur*|arbre*|jardin*|randonnee*|camping|pluie|neige|orage*"),
            Topic.STYLE to words("vetement*|mode|coiffure*|cheveux|maquillage*|baskets|robe*|tenue*|shopping|bijou*|vernis"),
            Topic.DANCE to words("danse*|choregraphie*|choree*|ballet|hip hop"),
            Topic.SEA to words("mer|plage*|ocean*|vague*|surf*|bateau*|piscine*|requin*|dauphin*|baleine*"),
            Topic.SCIENCE to words("science*|robot*|chimie|physique|experience*|volcan*|coder|programm*|ordinateur*|invention*"),
            Topic.FRIENDS to words("ami|amis|amie|amies|copain*|copine*|pote|potes|meilleur* ami*|anniversaire*|soiree|fete|bande"),
        ),
        Lang.EN to mapOf(
            Topic.MUSIC to words("music*|song*|concert*|guitar*|piano|drum*|rap|rock|album*|playlist*|singer*|kpop|k pop|band"),
            Topic.SPORT to words("soccer|football|basketball|match|sport*|practice|tennis|rugby|baseball|judo|bike|biking|running|skate*|swim*|team|gym|volleyball"),
            Topic.GAMES to words("video game*|videogame*|gaming|minecraft|fortnite|roblox|console*|switch|playstation|xbox|gamer*|zelda|mario|pokemon*|stream*"),
            Topic.ANIMALS to words("cat|cats|dog*|kitten*|puppy|puppies|rabbit*|bunny|horse*|bird*|hamster*|animal*|fish|dinosaur*"),
            Topic.ART to words("draw*|paint*|sketch*|pencil*|photo*|manga*|color*|art|sculpt*"),
            Topic.SPACE to words("space|star|stars|planet*|rocket*|moon|mars|astronaut*|galaxy|galaxies|alien*"),
            Topic.FOOD to words("cook*|cake*|pizza*|chocolate|recipe*|burger*|taco*|bak*|ice cream|candy"),
            Topic.SCHOOL to words("school*|class|classes|homework|test|tests|teacher*|math|maths|exam*|grade*|study*|college"),
            Topic.SCREEN to words("movie*|film*|series|show|netflix|cinema|anime|episode*|actor*|actress*|tiktok*|youtube*|video|videos"),
            Topic.BOOKS to words("book*|novel*|read|reading|comic*|library|webtoon*|poem*"),
            Topic.NATURE to words("forest*|mountain*|plant*|flower*|tree*|garden*|hike|hiking|camping|rain*|snow*|storm*"),
            Topic.STYLE to words("clothes|fashion|haircut|hair|makeup|sneakers|dress*|outfit*|shopping|jewel*|nail polish"),
            Topic.DANCE to words("dance*|dancing|choreo*|ballet|hip hop"),
            Topic.SEA to words("sea|beach*|ocean*|wave*|surf*|boat*|pool|shark*|dolphin*|whale*"),
            Topic.SCIENCE to words("science*|robot*|chemistry|physics|experiment*|volcano*|coding|code|program*|computer*|invent*"),
            Topic.FRIENDS to words("friend*|bestie*|bff|birthday*|party|parties|sleepover"),
        ),
        Lang.ES to mapOf(
            Topic.MUSIC to words("musica*|cancion*|concierto*|guitarra*|piano|bateria|rap|rock|album*|playlist*|cantante*|kpop|k pop|reggaeton|banda"),
            Topic.SPORT to words("futbol|basquet*|basket*|partido*|deporte*|entrenamiento*|tenis|beisbol|judo|bici*|correr|skate*|patineta|natacion|equipo|gimnasio|voleibol"),
            Topic.GAMES to words("videojuego*|minecraft|fortnite|roblox|consola*|switch|playstation|xbox|gamer*|zelda|mario|pokemon*|stream*"),
            Topic.ANIMALS to words("gato*|gatito*|perro*|perrito*|cachorro*|conejo*|caballo*|pajaro*|hamster*|animal|animales|pez|peces|dinosaurio*"),
            Topic.ART to words("dibuj*|pintura*|pintar|boceto*|lapiz|lapices|foto*|manga*|color*|arte|escultura*"),
            Topic.SPACE to words("espacio|estrella*|planeta*|cohete*|luna|marte|astronauta*|galaxia*|alien*|extraterrestre*"),
            Topic.FOOD to words("cocin*|pastel*|pizza*|chocolate*|receta*|hamburguesa*|taco*|helado*|dulce|dulces|arepa*|empanada*"),
            Topic.SCHOOL to words("escuela|colegio|cole|clase*|tarea*|prueba*|profe*|maestr*|mate|matematicas|examen*|estudi*|prepa|secundaria|liceo"),
            Topic.SCREEN to words("pelicula*|peli|pelis|serie*|netflix|cine|anime*|episodio*|capitulo*|actor*|actriz*|tiktok*|youtube*|video|videos"),
            Topic.BOOKS to words("libro*|novela*|leer|leyendo|comic*|biblioteca|webtoon*|poema*"),
            Topic.NATURE to words("bosque*|montana*|planta*|flor|flores|arbol*|jardin*|senderismo|acampar|lluvia|nieve|tormenta*"),
            Topic.STYLE to words("ropa|moda|corte de pelo|cabello|maquillaje|tenis nuevos|vestido*|outfit*|compras|joya*|unas pintadas"),
            Topic.DANCE to words("baile*|bailar|bailando|coreo*|ballet|hip hop|perreo"),
            Topic.SEA to words("mar|playa*|oceano*|olas|surf*|barco*|alberca*|piscina*|pileta*|tiburon*|delfin*|ballena*"),
            Topic.SCIENCE to words("ciencia*|robot*|quimica|fisica|experimento*|volcan*|codigo|program*|computadora*|invento*"),
            Topic.FRIENDS to words("amigo*|amiga*|mejor amig*|cumple*|fiesta*|pijamada*|cuate*|parce*"),
        ),
    )

    /**
     * Numéros d'aide par pays. À vérifier avant toute publication, puis à chaque
     * version : voir docs/AIDE.md. Nul : on renvoie vers les secours et un adulte.
     */
    fun helpline(country: String): String? = when (country.uppercase()) {
        "FR" -> "3114"
        "US", "CA" -> "988"
        "GB", "IE" -> "116 123"
        "ES" -> "024"
        "MX" -> "800 911 2000"
        "AR" -> "0800 345 1435"
        "CO" -> "106"
        "CL" -> "*4141"
        else -> null
    }
}
