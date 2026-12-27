# Moflo

Une petite créature qui vit dans ton téléphone. Chacune est unique, a sa propre
vie, apprend de la personne qui s'en occupe, et rencontre celles des amis dans
la cour de récréation. Android 7 et plus. Ni compte, ni serveur, ni publicité :
l'application ne demande même pas l'accès à internet.

« Moflo » est un nom provisoire.

- [PLAN.md](PLAN.md) : la vision, les choix, les phases et leur état
- [docs/AIDE.md](docs/AIDE.md) : les numéros d'écoute, **à vérifier avant toute diffusion**
- `prototype/index.html` : le générateur de créatures dans un navigateur

## Construire

    make test          # tests JVM
    make apk           # APK de développement
    make install-apk   # l'installer sur l'appareil branché

## Où est quoi

| Dossier | Rôle |
| --- | --- |
| `core/` | Kotlin pur, testé : générateur, maillage, cerveau, apprentissage, langage, rencontres, mouvements |
| `gl/` | OpenGL ES 2 : décor, créatures, boucle de rendu, scènes |
| `app/` | Interface Compose, fond d'écran animé, widget, voix |
| `resources/brain.fuzzy` | Les règles de comportement, à modifier sans toucher au code |

## Essayer une situation

La version de développement accepte des raccourcis :

    adb shell am start -n org.moflo.app/.MainActivity --es seed luna7 --ei days 25 \
      --ei moments 200 --es topics SPORT,SPACE --es tricks SPIN --es activity DANCE
    adb shell am start -n org.moflo.app/.MainActivity --es guest kiwi22   # une rencontre
    adb shell am start -n org.moflo.app/.MainActivity --ez egg true       # revenir à l'œuf
    adb shell am start -n org.moflo.app/.MainActivity --es game PASS --ez auto true   # un mini-jeu (PASS, BOXES, ECHO), joué par un robot

`seed` et `egg` remplacent la créature du téléphone.
