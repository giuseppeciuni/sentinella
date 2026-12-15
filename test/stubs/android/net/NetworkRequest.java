// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net;
public class NetworkRequest {
    public static class Builder {
        public Builder addTransportType(int transportType) { return this; }
        public Builder removeCapability(int capability) { return this; }
        public NetworkRequest build() { return null; }
    }
}
