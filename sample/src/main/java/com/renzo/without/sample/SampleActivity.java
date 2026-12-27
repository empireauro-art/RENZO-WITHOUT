package com.renzo.without.sample;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;

public class SampleActivity extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Button b = new Button(this);
        b.setText("SEND HTTPS REQUEST");
        b.setOnClickListener(v -> new Thread(() -> {
            String result;
            try {
                HttpsURLConnection c = (HttpsURLConnection) new URL("https://example.com/").openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                c.setUseCaches(false);
                result = "HTTP " + c.getResponseCode() + "\nIssuer: "
                        + ((java.security.cert.X509Certificate) c.getServerCertificates()[0]).getIssuerX500Principal();
                c.disconnect();
            } catch (Exception e) { result = e.toString(); }
            String shown = result;
            runOnUiThread(() -> b.setText(shown));
        }).start());
        setContentView(b);
    }
}
