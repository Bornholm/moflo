ANDROID_HOME ?= $(HOME)/Android/Sdk
export ANDROID_HOME

APK := android/app/build/outputs/apk/debug/app-debug.apk

.PHONY: test apk release install-apk golden golden-fuzzy

test:
	cd android && ./gradlew testDebugUnitTest

apk:
	cd android && ./gradlew assembleDebug

# Fiches et maillages de référence tirés du prototype web : le générateur
# Kotlin doit donner les mêmes. À relancer seulement si le prototype change.
golden:
	node tools/golden.js > android/app/src/test/resources/golden.jsonl

# Envies de référence calculées par go-fuzzy : à relancer quand brain.fuzzy change.
golden-fuzzy:
	cd tools/fuzzy && go run . ../../android/app/src/main/resources/brain.fuzzy > ../../android/app/src/test/resources/fuzzy.jsonl

# Version : make release VERSION=0.1.0 (versionCode MAJEUR*10000 + MINEUR*100 + CORRECTIF).
VERSION ?= 0.0.1
VERSION_CODE = $(shell echo $(VERSION) | awk -F. '{ print $$1 * 10000 + $$2 * 100 + $$3 }')

# APK et AAB signés : MOFLO_KEYSTORE, MOFLO_KEYSTORE_PASSWORD, MOFLO_KEY_ALIAS
# et MOFLO_KEY_PASSWORD dans l'environnement.
release:
	cd android && ./gradlew assembleRelease bundleRelease -PversionName=$(VERSION) -PversionCode=$(VERSION_CODE)

install-apk: apk
	adb install -r $(APK)
