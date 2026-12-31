# Moflo

Une petite créature qui vit dans ton téléphone. Chacune est unique, a sa propre
vie, apprend de la personne qui s'en occupe, et rencontre celles des amis dans
la cour de récréation. Android 7 et plus. Ni compte, ni publicité, ni mesure
d'audience. Le jeu ne se connecte que pour chercher une nouvelle version sur
GitHub, une fois par jour au plus, et la télécharger si on le veut ; cela se
coupe dans le carnet.

« Moflo » est un nom provisoire.

- [docs/AIDE.md](docs/AIDE.md) : les numéros d'écoute, à revérifier à chaque version
- `prototype/index.html` : le générateur de créatures dans un navigateur

## Installer

Télécharger `moflo_X.Y.Z.apk` depuis la [dernière version](https://github.com/Bornholm/moflo/releases/latest),
puis ouvrir le fichier. Pour une mise à jour, l'installer par-dessus : désinstaller
le jeu effacerait la créature.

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
    adb shell am start -n org.moflo.app/.MainActivity --es game MATCH --es goal PAINT --ei energy 24   # le duel (POINTS, COLLECT, PAINT), avec tous les bonus
    adb shell am start -n org.moflo.app/.MainActivity --es screen GARDEN --es outside AUTUMN:CLEAR --ef hour 14 --es beds CARROT:20:10,TULIP:19:0   # le jardin, en automne

`seed` et `egg` remplacent la créature du téléphone.

## Publier une version

Un tag `vX.Y.Z` lance les tests, construit l'APK signé et le joint à une version
GitHub : `git tag v0.2.0 && git push origin v0.2.0`. Les secrets attendus sont
décrits dans `.github/workflows/release.yml`.

## Licence

Moflo est un logiciel libre, distribué sous licence [GNU GPL 3.0](LICENSE), sans
aucune garantie. La police Fredoka est sous licence
[SIL Open Font 1.1](docs/licenses/Fredoka-OFL.txt).
