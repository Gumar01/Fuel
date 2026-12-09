package kz.helios;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.math.BigDecimal;
import java.util.*;

public final class WebMain {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final FuelService service;
    private final Admin admin = new Admin("A1", "Администратор");
    WebMain(FuelService service) { this.service = service; }

    public static void main(String[] args) throws IOException {
        Path file = Path.of(args.length > 0 ? args[0] : "data/state.json");
        HttpServer server = new WebMain(new FuelService(file)).start(8080);
        System.out.println("HeliosFuel Web: http://localhost:" + server.getAddress().getPort());
        System.out.println("Откройте адрес в браузере. Для остановки нажмите Stop в IntelliJ IDEA.");
    }
    HttpServer start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", this::handle);
        server.setExecutor(java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "helios-web"); t.setDaemon(true); return t;
        }));
        server.start();
        return server;
    }
    private void handle(HttpExchange x) throws IOException {
        try {
            String host = x.getRequestHeaders().getFirst("Host");
            if (host == null || !(host.matches("localhost(:[0-9]+)?") || host.matches("127\\.0\\.0\\.1(:[0-9]+)?"))) {
                respond(x, 403, Map.of("error", "Разрешен только локальный доступ")); return;
            }
            String path = x.getRequestURI().getPath();
            String method = x.getRequestMethod();
            if (path.equals("/") && method.equals("GET")) {
                try (InputStream in = WebMain.class.getResourceAsStream("/web/index.html")) {
                    if (in == null) throw new IOException("Не найден веб-интерфейс");
                    send(x, 200, "text/html; charset=utf-8", in.readAllBytes());
                }
                return;
            }
            if (path.equals("/api/state") && method.equals("GET")) {
                respond(x, 200, state()); return;
            }
            if (!path.startsWith("/api/") || !method.equals("POST")) {
                respond(x, 404, Map.of("error", "Страница не найдена")); return;
            }
            String origin = x.getRequestHeaders().getFirst("Origin");
            String type = x.getRequestHeaders().getFirst("Content-Type");
            if ((origin != null && !origin.equals("http://" + host)) ||
                type == null || !type.toLowerCase(Locale.ROOT).startsWith("application/json")) {
                respond(x, 403, Map.of("error", "Недопустимый запрос")); return;
            }
            byte[] bytes = x.getRequestBody().readNBytes(65537);
            if (bytes.length > 65536) throw new FuelException("Слишком большой запрос");
            JsonNode b = JSON.readTree(bytes);
            if (b == null || !b.isObject()) throw new FuelException("Ожидается объект JSON");
            Object result = switch (path) {
                case "/api/register" -> customer(service.registerCustomer(str(b,"name")));
                case "/api/card" -> {
                    Customer c = service.findCustomer(str(b,"customerId"));
                    service.issueCard(c);
                    yield customer(service.findCustomer(c.getId()));
                }
                case "/api/quote" -> quote(service.preview(service.findCustomer(str(b,"customerId")),
                    service.getStation().findPump(str(b,"pumpId")), decimal(b,"liters"), integer(b,"points")));
                case "/api/sell" -> {
                    String id = str(b,"requestId");
                    service.sell(id, service.getOperator(), service.findCustomer(str(b,"customerId")),
                        service.getStation().findPump(str(b,"pumpId")), decimal(b,"liters"), integer(b,"points"),
                        bool(b,"confirmed"));
                    yield transaction(service.findTransaction(id));
                }
                case "/api/price" -> { service.changePrice(admin,str(b,"pumpId"),decimal(b,"price")); yield state(); }
                case "/api/restock" -> { service.restock(admin,str(b,"pumpId"),decimal(b,"liters")); yield state(); }
                case "/api/active" -> { service.setPumpActive(admin,str(b,"pumpId"),bool(b,"active")); yield state(); }
                default -> null;
            };
            if (result == null) respond(x,404,Map.of("error","Неизвестная операция"));
            else respond(x,200,result);
        } catch (FuelException | IllegalArgumentException | com.fasterxml.jackson.core.JsonProcessingException e) {
            respond(x,400,Map.of("error",e.getMessage()==null?"Некорректные данные":e.getMessage()));
        } catch (RuntimeException e) {
            respond(x,500,Map.of("error","Внутренняя ошибка сервера"));
        } finally { x.close(); }
    }
    private Map<String,Object> state() {
        return Map.of("station",service.getStation().getName(),
            "pumps",service.getStation().getPumps().stream().map(p -> Map.of(
                "id",p.getId(),"fuel",p.getFuelType().name(),"price",p.getPricePerLiter(),
                "stock",p.getAvailableLiters(),"active",p.isActive())).toList(),
            "customers",service.getCustomers().stream().map(WebMain::customer).toList(),
            "transactions",service.getAllHistory(admin).stream().map(WebMain::transaction).toList());
    }
    private static Map<String,Object> customer(Customer c) {
        Map<String,Object> m = new LinkedHashMap<>();
        m.put("id",c.getId()); m.put("name",c.getName());
        LoyaltyCard card = c.getCard();
        m.put("card",card==null?null:Map.of("number",card.getCardNumber(),"balance",card.getBalance(),
            "discount",card.getDiscountPerLiter()));
        return m;
    }
    private static Map<String,Object> quote(SaleQuote q) {
        return Map.of("gross",q.getGross(),"discount",q.getDiscount(),"redeemed",q.getRedeemed(),
            "cash",q.getCash(),"earned",q.getEarned());
    }
    private static Map<String,Object> transaction(Transaction t) {
        return Map.of("id",t.getId(),"customerId",t.getCustomer().getId(),"customer",t.getCustomer().getName(),
            "fuel",t.getPump().getFuelType().name(),"pump",t.getPump().getId(),"liters",t.getLiters(),
            "price",t.getUnitPrice(),"time",t.getCreatedAt().toString(),"quote",quote(t.getQuote()),
            "receipt",t.getReceipt().format(t));
    }
    private static String str(JsonNode b,String k) {
        JsonNode v=b.path(k); if(!v.isTextual()||v.asText().isBlank()) throw new FuelException("Заполните поле "+k);
        return v.asText();
    }
    private static BigDecimal decimal(JsonNode b,String k) {
        JsonNode v=b.path(k); if(!v.isNumber()&&!v.isTextual()) throw new FuelException("Введите число: "+k);
        return new BigDecimal(v.asText());
    }
    private static int integer(JsonNode b,String k) {
        return decimal(b,k).intValueExact();
    }
    private static boolean bool(JsonNode b,String k) {
        if(!b.path(k).isBoolean()) throw new FuelException("Требуется подтверждение");
        return b.path(k).asBoolean();
    }
    private static void respond(HttpExchange x,int status,Object body) throws IOException {
        send(x,status,"application/json; charset=utf-8",JSON.writeValueAsBytes(body));
    }
    private static void send(HttpExchange x,int status,String type,byte[] body) throws IOException {
        x.getResponseHeaders().set("Content-Type",type);
        x.getResponseHeaders().set("Cache-Control","no-store");
        x.getResponseHeaders().set("X-Content-Type-Options","nosniff");
        x.sendResponseHeaders(status,body.length);
        try(OutputStream out=x.getResponseBody()){out.write(body);}
    }
}
