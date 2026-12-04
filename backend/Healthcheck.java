import java.net.URI;
import java.net.http.*;
import java.time.Duration;
class Healthcheck {
    public static void main(String[] args) throws Exception {
        var client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var request=HttpRequest.newBuilder(URI.create("http://localhost:8080/actuator/health"))
            .timeout(Duration.ofSeconds(3)).GET().build();
        System.exit(client.send(request,HttpResponse.BodyHandlers.discarding()).statusCode()==200 ? 0 : 1);
    }
}
