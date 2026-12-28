package kr.edu.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

@Service
public class Integrations {
    private final Environment settings;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    public enum Delivery { SENT, UNAVAILABLE, REJECTED, UNKNOWN }

    public Integrations(Environment settings, ObjectMapper json) { this.settings = settings; this.json = json; }

    public boolean smsConfigured() { return !setting("aligo.key").isBlank() && !setting("aligo.user-id").isBlank() && !setting("aligo.sender").isBlank(); }

    public boolean sms(String phone, String message) {
        return smsDelivery(phone, message) == Delivery.SENT;
    }

    public Delivery smsDelivery(String phone, String message) {
        String key = setting("aligo.key");
        String user = setting("aligo.user-id");
        String sender = setting("aligo.sender");
        if (key.isBlank() || user.isBlank() || sender.isBlank()) {
            return Delivery.UNAVAILABLE;
        }
        return aligo("https://apis.aligo.in/send/", Map.of("key", key, "user_id", user,
            "sender", sender, "receiver", phone, "msg", message), "result_code", 1);
    }

    private Delivery aligo(String url, Map<String, String> parameters, String field, int success) {
        try {
            var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(form(parameters))).build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    return Delivery.UNKNOWN;
                }
                var result = json.readTree(body.readNBytes(32 * 1024)).path(field);
                if (result.isMissingNode()) {
                    return Delivery.UNKNOWN;
                }
                return result.asInt(Integer.MIN_VALUE) == success ? Delivery.SENT : Delivery.REJECTED;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Delivery.UNKNOWN;
        } catch (Exception e) {
            return Delivery.UNKNOWN;
        }
    }

    public String setting(String name) {
        return settings.getProperty("edu." + name, "").strip();
    }

    private static String form(Map<String, String> params) {
        return params.entrySet().stream().map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
            + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
    }
}
