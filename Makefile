SHELL := /bin/bash
.SHELLFLAGS := -eu -o pipefail -c
.ONESHELL:
.SILENT:
.DEFAULT_GOAL := help

GRADLE_DIR  := android
BUILD_FILE  := android/app/build.gradle.kts
RELEASE_APK := android/app/build/outputs/apk/release/app-release.apk
DIST_DIR    := releases
APP         := cartada-vision
REPO        := TheCartada/cartada-vision

.PHONY: help build version release

help:
	echo "Uso:"
	echo "  make release VERSION=1.2.0   # usa a versão exata (X.Y.Z)"
	echo "  make release bump=minor      # 1.1.0 -> 1.2.0"
	echo "  make release bump=major      # 1.2.3 -> 2.0.0"
	echo "  make release bump=patch      # 1.2.3 -> 1.2.4"
	echo "  make version bump=minor      # mostra o cálculo, sem alterar nem publicar"
	echo "  make build                   # só ./gradlew assembleRelease"
	echo ""
	echo "make release: calcula a versão, gera APK release assinado e minificado,"
	echo "salva $(DIST_DIR)/$(APP)-vX.Y.Z.apk, commita, cria a tag e publica no GitHub."
	echo ""
	echo "Assinatura: android/keystore.properties (fora do Git) ou as variáveis"
	echo "KEYSTORE_FILE, KEYSTORE_PASSWORD, KEY_ALIAS e KEY_PASSWORD."

build:
	(cd $(GRADLE_DIR) && ./gradlew assembleRelease)
	if [ ! -f "$(RELEASE_APK)" ]; then
	  echo "erro: o APK release não saiu como $(RELEASE_APK)." >&2
	  echo "Confira a assinatura em android/keystore.properties ou nas variáveis KEYSTORE_*." >&2
	  exit 1
	fi
	echo "APK: $(RELEASE_APK)"

version:
	fail() { echo "erro: $$*" >&2; exit 2; }

	current_name=$$(sed -nE 's/.*versionName = "([^"]+)".*/\1/p' "$(BUILD_FILE)" | head -n1)
	current_code=$$(sed -nE 's/.*versionCode = ([0-9]+).*/\1/p' "$(BUILD_FILE)" | head -n1)
	[ -n "$$current_name" ] || fail "não achei versionName em $(BUILD_FILE)"
	[ -n "$$current_code" ] || fail "não achei versionCode em $(BUILD_FILE)"
	[[ "$$current_name" =~ ^[0-9]+\.[0-9]+\.[0-9]+$$ ]] || fail "versionName atual '$$current_name' não está em X.Y.Z"

	bump_kind='$(bump)'
	new='$(VERSION)'
	if [ -n "$(VERSION)" ] && [ -n "$$bump_kind" ]; then fail "use VERSION=X.Y.Z ou bump=major|minor|patch, não os dois"; fi

	if [ -n "$$new" ]; then
	  :
	elif [ -n "$$bump_kind" ]; then
	  case "$$bump_kind" in
	    major|minor|patch) : ;;
	    *) fail "bump inválido: '$$bump_kind'. Use bump=major, bump=minor ou bump=patch" ;;
	  esac
	  IFS=. read -r major minor patch <<<"$$current_name"
	  case "$$bump_kind" in
	    major) major=$$((major + 1)); minor=0; patch=0 ;;
	    minor) minor=$$((minor + 1)); patch=0 ;;
	    patch) patch=$$((patch + 1)) ;;
	  esac
	  new="$$major.$$minor.$$patch"
	else
	  fail "informe a versão: make release VERSION=X.Y.Z ou make release bump=major|minor|patch (veja make help)"
	fi

	[[ "$$new" =~ ^[0-9]+\.[0-9]+\.[0-9]+$$ ]] || fail "versão inválida: '$$new'. Use X.Y.Z (ex.: 1.2.0); para 0.1 use bump=minor"
	echo "Versão: $$current_name (code $$current_code) -> $$new (code $$((current_code + 1)))"

release:
	fail() { echo "erro: $$*" >&2; exit 2; }

	# ---------- versão ----------
	current_name=$$(sed -nE 's/.*versionName = "([^"]+)".*/\1/p' "$(BUILD_FILE)" | head -n1)
	current_code=$$(sed -nE 's/.*versionCode = ([0-9]+).*/\1/p' "$(BUILD_FILE)" | head -n1)
	[ -n "$$current_name" ] || fail "não achei versionName em $(BUILD_FILE)"
	[ -n "$$current_code" ] || fail "não achei versionCode em $(BUILD_FILE)"
	[[ "$$current_name" =~ ^[0-9]+\.[0-9]+\.[0-9]+$$ ]] || fail "versionName atual '$$current_name' não está em X.Y.Z"

	bump_kind='$(bump)'
	new='$(VERSION)'
	if [ -n "$(VERSION)" ] && [ -n "$$bump_kind" ]; then fail "use VERSION=X.Y.Z ou bump=major|minor|patch, não os dois"; fi

	if [ -n "$$new" ]; then
	  :
	elif [ -n "$$bump_kind" ]; then
	  case "$$bump_kind" in
	    major|minor|patch) : ;;
	    *) fail "bump inválido: '$$bump_kind'. Use bump=major, bump=minor ou bump=patch" ;;
	  esac
	  IFS=. read -r major minor patch <<<"$$current_name"
	  case "$$bump_kind" in
	    major) major=$$((major + 1)); minor=0; patch=0 ;;
	    minor) minor=$$((minor + 1)); patch=0 ;;
	    patch) patch=$$((patch + 1)) ;;
	  esac
	  new="$$major.$$minor.$$patch"
	else
	  fail "informe a versão: make release VERSION=X.Y.Z ou make release bump=major|minor|patch (veja make help)"
	fi

	[[ "$$new" =~ ^[0-9]+\.[0-9]+\.[0-9]+$$ ]] || fail "versão inválida: '$$new'. Use X.Y.Z (ex.: 1.2.0); para 0.1 use bump=minor"
	new_code=$$((current_code + 1))

	if git rev-parse -q --verify "refs/tags/v$$new" >/dev/null; then
	  fail "a tag v$$new já existe"
	fi

	# ---------- pré-condições ----------
	[ -z "$$(git status --porcelain)" ] || fail "há mudanças não commitadas. Faça commit ou stash antes do release"
	branch=$$(git rev-parse --abbrev-ref HEAD)
	[ "$$branch" = "main" ] || fail "branch atual é '$$branch'; o release sai do main"

	gh auth status >/dev/null 2>&1 || fail "gh não está autenticado. Rode: gh auth login"

	if [ -n "$${KEYSTORE_FILE:-}" ]; then
	  [ -n "$${KEYSTORE_PASSWORD:-}" ] || fail "KEYSTORE_PASSWORD não definido"
	  [ -n "$${KEY_ALIAS:-}" ] || fail "KEY_ALIAS não definido"
	  [ -n "$${KEY_PASSWORD:-}" ] || fail "KEY_PASSWORD não definido"
	  if [ ! -f "$${KEYSTORE_FILE}" ] && [ ! -f "$(GRADLE_DIR)/$${KEYSTORE_FILE}" ]; then
	    fail "KEYSTORE_FILE não encontrado: $${KEYSTORE_FILE}"
	  fi
	elif [ -f "$(GRADLE_DIR)/keystore.properties" ]; then
	  for key in storeFile storePassword keyAlias keyPassword; do
	    grep -qE "^[[:space:]]*$$key[[:space:]]*=" "$(GRADLE_DIR)/keystore.properties" || fail "falta $$key em $(GRADLE_DIR)/keystore.properties"
	  done
	else
	  echo "erro: keystore de release não configurado." >&2
	  echo "" >&2
	  echo "Crie uma vez, fora do Git:" >&2
	  echo "  keytool -genkeypair -v -keystore android/keystore.jks -alias cartada \\" >&2
	  echo "    -keyalg RSA -keysize 2048 -validity 10000" >&2
	  echo "" >&2
	  echo "E crie android/keystore.properties (também fora do Git):" >&2
	  echo "  storeFile=keystore.jks" >&2
	  echo "  storePassword=SUA_SENHA" >&2
	  echo "  keyAlias=cartada" >&2
	  echo "  keyPassword=SUA_SENHA" >&2
	  echo "" >&2
	  echo "Ou exporte KEYSTORE_FILE, KEYSTORE_PASSWORD, KEY_ALIAS e KEY_PASSWORD." >&2
	  exit 2
	fi

	prev_tag=$$(git describe --tags --abbrev=0 2>/dev/null || true)

	echo "Versão: $$current_name (code $$current_code) -> $$new (code $$new_code)"

	# ---------- build ----------
	sed -i -E "s/(versionName = \")[^\"]+(\")/\1$$new\2/" "$(BUILD_FILE)"
	sed -i -E "s/(versionCode = )[0-9]+/\1$$new_code/" "$(BUILD_FILE)"
	grep -q "versionName = \"$$new\"" "$(BUILD_FILE)" || { git checkout -- "$(BUILD_FILE)"; fail "não consegui escrever a versionName"; }
	grep -q "versionCode = $$new_code" "$(BUILD_FILE)" || { git checkout -- "$(BUILD_FILE)"; fail "não consegui escrever o versionCode"; }

	echo "Compilando APK release (assinado, R8/minify)..."
	if ! (cd $(GRADLE_DIR) && ./gradlew assembleRelease); then
	  git checkout -- "$(BUILD_FILE)"
	  fail "o build release falhou; a versão foi restaurada e nada foi publicado"
	fi
	if [ ! -f "$(RELEASE_APK)" ]; then
	  git checkout -- "$(BUILD_FILE)"
	  fail "APK release não gerado em $(RELEASE_APK); confira o keystore"
	fi

	# ---------- artefato ----------
	mkdir -p $(DIST_DIR)
	asset="$(DIST_DIR)/$(APP)-v$$new.apk"
	cp "$(RELEASE_APK)" "$$asset"
	echo "APK: $$asset"

	# ---------- commit, tag e push ----------
	git add "$(BUILD_FILE)"
	git commit -m "chore(release): v$$new"
	git tag -a "v$$new" -m "v$$new"

	if [ -n "$$prev_tag" ]; then
	  notes=$$(git log "$$prev_tag..HEAD" --oneline)
	else
	  notes=$$(git log --oneline -10)
	fi
	[ -n "$$notes" ] || notes="Release v$$new"

	git push origin HEAD:main
	git push origin "v$$new"

	# ---------- GitHub release ----------
	echo "Publicando v$$new no GitHub..."
	gh release create "v$$new" "$$asset" --repo "$(REPO)" --title "v$$new" --notes "$$notes"

	asset_name=$$(basename "$$asset")
	if ! gh release view "v$$new" --repo "$(REPO)" --json assets --jq '.assets[].name' | grep -qx "$$asset_name"; then
	  fail "a release v$$new foi criada, mas sem o asset $$asset_name"
	fi

	url=$$(gh release view "v$$new" --repo "$(REPO)" --json url --jq '.url')
	echo "Release publicada: $$url"
