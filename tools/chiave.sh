#!/bin/bash
# Crea, una volta sola, la chiave privata che firma gli APK pubblicati di Sentinella.
# La lancia il proprietario sul suo PC, dalla cartella del progetto:
#
#     bash tools/chiave.sh
#
# La chiave finisce fuori dal repository, in ~/.sentinella/sentinella-release.keystore (PKCS12,
# RSA 4096, valida trent'anni), leggibile solo da chi la crea. La password si scrive due volte e
# non si vede; passa a keytool per l'ambiente, mai sulla riga di comando, che gli altri processi
# del PC possono leggere. Una chiave che c'è già non si sovrascrive mai: chi la perde non può
# più aggiornare l'app.
set -euo pipefail

dir="$HOME/.sentinella"
store="$dir/sentinella-release.keystore"
copy="$store.base64"
alias=sentinella

if ! command -v keytool > /dev/null; then
    # strumenti.sh si legge con il punto: mette java e keytool in questa shell
    . "$(dirname "$0")/strumenti.sh"
fi

if [ -e "$store" ]; then
    echo "La chiave c'è già: $store"
    echo "Non la sovrascrivo. Se vuoi davvero una chiave nuova, sappi che gli APK firmati con"
    echo "quella nuova non aggiornano quelli già installati: chi ha l'app dovrebbe disinstallarla"
    echo "e perdere i suoi dati. Sposta prima la vecchia chiave altrove, a mano."
    exit 1
fi

umask 077
mkdir -p "$dir"
chmod 700 "$dir"

echo "Scegli la password della chiave: almeno 12 caratteri. Non si vede mentre la scrivi."
IFS= read -r -s -p "Password: " password
echo
IFS= read -r -s -p "Ripetila: " again
echo
if [ "$password" != "$again" ]; then
    echo "Le due password sono diverse: non ho creato nulla. Riprova."
    exit 1
fi
if [ "${#password}" -lt 12 ]; then
    echo "La password è troppo corta: non ho creato nulla. Riprova con almeno 12 caratteri."
    exit 1
fi
unset again

# Il certificato entra in ogni APK e chiunque può leggerlo: solo il nome dell'app, nessun dato
# della persona
SENTINELLA_KEYSTORE_PASSWORD="$password" keytool -genkeypair -noprompt \
    -keystore "$store" -storetype PKCS12 -alias "$alias" \
    -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=Sentinella" \
    -storepass:env SENTINELLA_KEYSTORE_PASSWORD > /dev/null
chmod 600 "$store"
base64 -w 0 "$store" > "$copy"
chmod 600 "$copy"
cert=$(SENTINELLA_KEYSTORE_PASSWORD="$password" keytool -exportcert -rfc -keystore "$store" \
    -alias "$alias" -storepass:env SENTINELLA_KEYSTORE_PASSWORD)
unset password
fingerprint=$(printf '%s\n' "$cert" | tr -d '\r' | sed -n '/^-----BEGIN/,/^-----END/p' \
    | sed '/^-----/d' | base64 -d | sha256sum | cut -d ' ' -f 1 \
    | tr 'a-f' 'A-F' | sed 's/../&:/g; s/:$//')

cat <<FINE

Fatto. La chiave privata è in:
    $store
La sua impronta SHA-256, che le note di ogni versione pubblicata riportano:
    $fingerprint

Adesso, su GitHub, apri il repository, poi Settings > Secrets and variables > Actions, e con
«New repository secret» crea due segreti:

1. Nome: SENTINELLA_KEYSTORE_BASE64
   Valore: tutto il contenuto del file
       $copy
   (una riga sola, lunga: aprilo con un editor di testo, seleziona tutto, copia e incolla).
2. Nome: SENTINELLA_KEYSTORE_PASSWORD
   Valore: la password che hai appena scritto.

Dopo averli incollati puoi cancellare il file .base64: è la stessa chiave, scritta in un altro
modo, e non serve più. La chiave vera resta nel file .keystore.

IMPORTANTE: copia adesso il file .keystore su un altro supporto (una chiavetta da tenere in un
cassetto, un disco esterno), e la password in un posto diverso (un gestore di password, o su
carta). Senza questa chiave e questa password nessuno, nemmeno tu, potrà più aggiornare l'app:
chi l'ha installata dovrebbe disinstallarla e perdere i suoi dati. E chi le avesse entrambe
potrebbe firmare un falso aggiornamento: non metterle mai nel repository né mandarle a nessuno.
FINE
