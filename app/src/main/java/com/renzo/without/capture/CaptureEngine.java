package com.renzo.without.capture;

import com.renzo.without.parser.SdkParser;

/** Contract for a future forwarding engine. No implementation or VpnService exists yet. */
public interface CaptureEngine {
    enum Mode { PASSIVE, TLS_INSPECTION }
    interface Listener {
        /** packageName is null when the connection owner cannot be resolved. */
        void onConnection(String packageName, String host, String protocol, long time);
        void onIdentifiers(String packageName, SdkParser.Result result, long time);
        void onError(String message);
    }
    void start(Mode mode, java.util.Set<String> packages, Listener listener);
    void stop();
}
