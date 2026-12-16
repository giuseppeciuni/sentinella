# Mette java e gradle a disposizione di questa shell, senza installare nulla nel sistema.
# Si usa con il punto davanti, dalla cartella del progetto:
#
#     . tools/strumenti.sh && java tools/Controlli.java
#
# Se un JDK 17 o 21 e Gradle 8.13 ci sono già, usa quelli. Altrimenti li scarica una volta sola
# (circa 340 MB) dai siti ufficiali nella cache della persona, ~/.cache/sentinella, e controlla
# l'impronta SHA-256: un file diverso da quello atteso si butta via. Per toglierli basta
# cancellare quella cartella.

_sentinella_scarica() {
    # $1 indirizzo, $2 impronta, $3 cartella in cui finisce
    local pacco="$3.scaricato" nuova="$3.nuova"
    echo "Scarico $(basename "$3") da ${1%%/releases*}" >&2
    rm -rf "$nuova"
    mkdir -p "$nuova" || return 1
    if ! curl -fsSL -o "$pacco" "$1"; then
        echo "Non riesco a scaricarlo: controlla il collegamento a Internet." >&2
        rm -rf "$pacco" "$nuova"
        return 1
    fi
    if ! echo "$2  $pacco" | sha256sum -c --status; then
        echo "Impronta diversa da quella attesa: scarto il file." >&2
        rm -rf "$pacco" "$nuova"
        return 1
    fi
    case "$1" in
        # jar apre anche gli zip, ma non rimette i permessi di esecuzione
        *.zip) (cd "$nuova" && jar xf "$pacco" && chmod +x ./*/bin/*) ;;
        *) tar -xzf "$pacco" -C "$nuova" ;;
    esac
    # Dentro il pacco c'è una cartella sola: prende il nome definitivo solo a lavoro finito
    mv "$nuova"/* "$3" && rm -rf "$pacco" "$nuova"
}

_sentinella_strumenti() {
    local cache="${XDG_CACHE_HOME:-$HOME/.cache}/sentinella"
    local jdk="$cache/jdk-21.0.13.1" gradle="$cache/gradle-8.13"
    if [ ! -d "$jdk" ]; then
        case "$(javac -version 2>&1)" in
            "javac 17"* | "javac 21"*) jdk="" ;;
            *)
                if [ "$(uname -sm)" != "Linux x86_64" ]; then
                    echo "Installa un JDK 17 o 21: so scaricarlo solo per Linux a 64 bit." >&2
                    return 1
                fi
                _sentinella_scarica "https://github.com/adoptium/temurin21-binaries/releases/\
download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz" \
                    bb8a93f9ae6e7a693b2b721e85dbeff26ae1a77447985a8d7afcdd9c7cf6222e "$jdk" \
                    || return 1
                ;;
        esac
    fi
    if [ -n "$jdk" ]; then
        export JAVA_HOME="$jdk" PATH="$jdk/bin:$PATH"
    fi
    if [ ! -d "$gradle" ]; then
        case "$(gradle --version 2>&1)" in
            *"Gradle 8.13"*) return 0 ;;
        esac
        _sentinella_scarica "https://services.gradle.org/distributions/gradle-8.13-bin.zip" \
            20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78 "$gradle" \
            || return 1
    fi
    export PATH="$gradle/bin:$PATH"
}

_sentinella_strumenti
