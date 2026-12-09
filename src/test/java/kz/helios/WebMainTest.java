package kz.helios;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class WebMainTest {
    @TempDir Path dir;
    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();
    private HttpResponse<String> get(String base,String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base+path)).GET().build(),HttpResponse.BodyHandlers.ofString());
    }
    private HttpResponse<String> post(String base,String path,String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base+"/api/"+path))
            .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body))
            .build(),HttpResponse.BodyHandlers.ofString());
    }
    @Test void browserApiUsesJavaAndPersistsSale() throws Exception {
        Path file=dir.resolve("state.json");
        Files.copy(Path.of("data/example.json"),file);
        HttpServer server=new WebMain(new FuelService(file)).start(0);
        String base="http://127.0.0.1:"+server.getAddress().getPort();
        try {
            var page=get(base,"/");
            assertEquals(200,page.statusCode());
            assertTrue(page.body().contains("HeliosFuel"));
            String payload="{\"customerId\":\"C-DEMO\",\"pumpId\":\"P1\",\"liters\":\"20\",\"points\":300";
            var q=post(base,"quote",payload+"}");
            assertEquals(200,q.statusCode());
            assertEquals(4660,json.readTree(q.body()).path("cash").asInt());
            var receipt=post(base,"sell",payload+",\"requestId\":\"web-test\",\"confirmed\":true}");
            assertEquals(200,receipt.statusCode());
            assertTrue(json.readTree(receipt.body()).path("receipt").asText().contains("4660.00"));
            JsonNode state=json.readTree(get(base,"/api/state").body());
            assertEquals(293,state.path("customers").get(0).path("card").path("balance").asInt());
            assertEquals(980,state.path("pumps").get(0).path("stock").asInt());
            assertEquals(293,new FuelService(file).findCustomer("C-DEMO").getCard().getBalance());
            assertEquals(400,post(base,"sell",payload+",\"requestId\":\"web-test\",\"confirmed\":true}").statusCode());
        } finally {server.stop(0);}
    }
    @Test void registrationCardAndAdmin() throws Exception {
        HttpServer server=new WebMain(new FuelService(dir.resolve("state.json"))).start(0);
        String base="http://127.0.0.1:"+server.getAddress().getPort();
        try {
            var registered=post(base,"register","{\"name\":\"Тест\"}");
            assertEquals(200,registered.statusCode());
            String id=json.readTree(registered.body()).path("id").asText();
            assertEquals(200,post(base,"card","{\"customerId\":\""+id+"\"}").statusCode());
            assertEquals(200,post(base,"price","{\"pumpId\":\"P1\",\"price\":\"280\"}").statusCode());
            assertEquals(200,post(base,"restock","{\"pumpId\":\"P1\",\"liters\":\"100\"}").statusCode());
            assertEquals(200,post(base,"active","{\"pumpId\":\"P1\",\"active\":false}").statusCode());
            JsonNode state=json.readTree(get(base,"/api/state").body());
            assertEquals(280,state.path("pumps").get(0).path("price").asInt());
            assertEquals(1100,state.path("pumps").get(0).path("stock").asInt());
            assertFalse(state.path("pumps").get(0).path("active").asBoolean());
        } finally {server.stop(0);}
    }
}
