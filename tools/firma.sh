#!/bin/bash
# Controlla la firma di un APK da pubblicare: valida, fatta con la chiave privata data e con
# nessun'altra, e soprattutto non con la chiave del repository (app/sentinella.keystore), la cui
# password è pubblica: con quella chiunque firmerebbe un falso aggiornamento.
#
# Uso, dalla cartella del progetto:
#     SENTINELLA_KEYSTORE_PASSWORD=... tools/firma.sh file.apk chiave.keystore alias
# Serve apksigner, degli strumenti di compilazione dell'SDK Android: lo cerca in APKSIGNER, poi
# in $ANDROID_HOME/build-tools. Scrive sull'uscita solo l'impronta SHA-256 del certificato, in
# esadecimale minuscolo; ogni messaggio va sull'uscita degli errori. Non stampa la password.
set -euo pipefail

if [ $# -ne 3 ]; then
    echo "Uso: tools/firma.sh file.apk chiave.keystore alias" >&2
    exit 2
fi
apk=$1
store=$2
alias=$3
if [ -z "${SENTINELLA_KEYSTORE_PASSWORD:-}" ]; then
    echo "Manca SENTINELLA_KEYSTORE_PASSWORD, la password della chiave privata." >&2
    exit 2
fi

signer=${APKSIGNER:-}
if [ -z "$signer" ]; then
    signer=$(ls -d "${ANDROID_HOME:-/nessuna}"/build-tools/*/apksigner 2>/dev/null \
        | sort -V | tail -n 1 || true)
fi
if [ -z "$signer" ]; then
    echo "Non trovo apksigner: imposta ANDROID_HOME o APKSIGNER." >&2
    exit 2
fi

# L'impronta che apksigner stampa è lo SHA-256 del certificato in forma binaria (DER): si calcola
# dal certificato che keytool scrive in base64, senza dipendere dalla lingua di keytool
fingerprint() {
    tr -d '\r' | sed -n '/^-----BEGIN/,/^-----END/p' | sed '/^-----/d' | base64 -d \
        | sha256sum | cut -d ' ' -f 1
}

if ! report=$("$signer" verify --print-certs "$apk"); then
    echo "La firma di $apk non è valida." >&2
    exit 1
fi
signed=$(printf '%s\n' "$report" \
    | sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: \([0-9a-f]*\)$/\1/p')
if [ "$(printf '%s\n' "$signed" | grep -c .)" -ne 1 ]; then
    echo "$apk deve avere una firma sola; ne trovo: $(printf '%s\n' "$signed" | grep -c .)." >&2
    exit 1
fi
if ! cert=$(keytool -exportcert -rfc -keystore "$store" -alias "$alias" \
        -storepass:env SENTINELLA_KEYSTORE_PASSWORD); then
    echo "Non riesco ad aprire la chiave privata $store: password o alias sbagliati." >&2
    exit 1
fi
private=$(printf '%s\n' "$cert" | fingerprint)
public=$(keytool -exportcert -rfc -keystore app/sentinella.keystore -alias androiddebugkey \
    -storepass android | fingerprint)
if [ "$signed" = "$public" ]; then
    echo "$apk è firmato con la chiave pubblica del repository: non va pubblicato." >&2
    exit 1
fi
if [ "$signed" != "$private" ]; then
    echo "$apk non è firmato con la chiave privata data." >&2
    exit 1
fi
echo "Firma valida, con la chiave privata e non con quella del repository." >&2
echo "$signed"
