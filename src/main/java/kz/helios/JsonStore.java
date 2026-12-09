package kz.helios;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

final class JsonStore {
    record State(Station station, Map<String, Customer> customers,
                 Map<String, Transaction> transactions, Operator operator) {}
    private final Path file;
    private final ObjectMapper mapper = new ObjectMapper()
        .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
        .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    JsonStore(Path file) { this.file = file.toAbsolutePath(); }

    State load() {
        if (Files.notExists(file)) return initial();
        try { return decode(mapper.readTree(file.toFile())); }
        catch (IOException | RuntimeException e) {
            throw new FuelException("Не удалось прочитать JSON; исходный файл сохранен", e);
        }
    }
    State copy(State state) { return decode(encode(state)); }
    void save(State state) {
        Path tmp = null;
        try {
            Files.createDirectories(file.getParent());
            tmp = Files.createTempFile(file.getParent(), "helios-", ".tmp");
            mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), encode(state));
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            throw new FuelException("Ошибка сохранения; операция отменена", e);
        } finally {
            if (tmp != null) try { Files.deleteIfExists(tmp); } catch (IOException ignored) {}
        }
    }
    private State initial() {
        List<Pump> pumps = new ArrayList<>();
        String[] prices = {"250", "300", "310", "100"};
        FuelType[] types = FuelType.values();
        for (int i = 0; i < types.length; i++) {
            pumps.add(new Pump("P" + (i + 1), types[i], new BigDecimal(prices[i]), new BigDecimal("1000"), true));
        }
        return new State(new Station("S1", "Helios Demo", "Алматы (учебная АЗС)", pumps),
            new HashMap<>(), new HashMap<>(), new Operator("O1", "Дежурный оператор"));
    }
    private ObjectNode encode(State s) {
        ObjectNode root = mapper.createObjectNode();
        root.put("schemaVersion", 1);
        ObjectNode op = root.putObject("operator");
        op.put("id", s.operator().getId()); op.put("name", s.operator().getName());
        ObjectNode station = root.putObject("station");
        station.put("id", s.station().getId()); station.put("name", s.station().getName());
        station.put("address", s.station().getAddress());
        ArrayNode pumps = station.putArray("pumps");
        for (Pump p : s.station().getPumps()) {
            ObjectNode n = pumps.addObject();
            n.put("id", p.getId()); n.put("fuelType", p.getFuelType().name());
            n.put("price", p.getPricePerLiter()); n.put("stock", p.getAvailableLiters()); n.put("active", p.isActive());
        }
        ArrayNode customers = root.putArray("customers");
        for (Customer c : s.customers().values()) {
            ObjectNode n = customers.addObject();
            n.put("id", c.getId()); n.put("name", c.getName());
            if (c.getCard() != null) {
                LoyaltyCard card = c.getCard(); ObjectNode cn = n.putObject("card");
                cn.put("number", card.getCardNumber()); cn.put("balance", card.getBalance());
                cn.put("discount", card.getDiscountPerLiter());
            } else n.putNull("card");
        }
        ArrayNode sales = root.putArray("transactions");
        for (Transaction t : s.transactions().values()) {
            ObjectNode n = sales.addObject();
            n.put("id", t.getId()); n.put("requestId", t.getRequestId());
            n.put("customerId", t.getCustomer().getId()); n.put("operatorId", t.getOperator().getId());
            n.put("pumpId", t.getPump().getId()); n.put("liters", t.getLiters()); n.put("unitPrice", t.getUnitPrice());
            n.put("createdAt", t.getCreatedAt().toString()); n.put("receiptNumber", t.getReceipt().getNumber());
            n.put("issuedAt", t.getReceipt().getIssuedAt().toString());
            SaleQuote q = t.getQuote(); ObjectNode qn = n.putObject("quote");
            qn.put("gross", q.getGross()); qn.put("discount", q.getDiscount()); qn.put("redeemed", q.getRedeemed());
            qn.put("cash", q.getCash()); qn.put("earned", q.getEarned());
        }
        return root;
    }
    private State decode(JsonNode root) {
        if (integer(root, "schemaVersion") != 1) throw new FuelException("Неизвестная версия JSON");
        JsonNode o = root.required("operator");
        Operator operator = new Operator(string(o,"id"), string(o,"name"));
        JsonNode st = root.required("station"); List<Pump> pumps = new ArrayList<>();
        for (JsonNode p : array(st,"pumps")) {
            JsonNode active = p.required("active");
            if (!active.isBoolean()) throw new FuelException("Некорректный статус колонки");
            pumps.add(new Pump(string(p,"id"), FuelType.valueOf(string(p,"fuelType")),
                decimal(p,"price"), decimal(p,"stock"), active.booleanValue()));
        }
        Station station = new Station(string(st,"id"), string(st,"name"), string(st,"address"), pumps);
        Map<String, Customer> customers = new HashMap<>();
        Set<String> cards = new HashSet<>();
        for (JsonNode n : array(root,"customers")) {
            Customer c = new Customer(string(n,"id"), string(n,"name"));
            JsonNode cn = n.required("card");
            if (!cn.isNull()) {
                LoyaltyCard card = new LoyaltyCard(string(cn,"number"), integer(cn,"balance"), decimal(cn,"discount"));
                unique(cards, card.getCardNumber()); c.attachCard(card);
            }
            if (customers.putIfAbsent(c.getId(),c) != null) throw new FuelException("Повтор ID клиента");
        }
        Map<String, Transaction> transactions = new HashMap<>();
        Set<String> ids = new HashSet<>(), receipts = new HashSet<>();
        for (JsonNode n : array(root,"transactions")) {
            if (!operator.getId().equals(string(n,"operatorId"))) throw new FuelException("Неизвестный оператор");
            Customer c = customers.get(string(n,"customerId"));
            Pump p = station.findPump(string(n,"pumpId"));
            JsonNode q = n.required("quote");
            SaleQuote quote = new SaleQuote(decimal(q,"gross"), decimal(q,"discount"), integer(q,"redeemed"),
                decimal(q,"cash"), integer(q,"earned"));
            Receipt receipt = new Receipt(string(n,"receiptNumber"), LocalDateTime.parse(string(n,"issuedAt")));
            Transaction t = new Transaction(string(n,"id"), string(n,"requestId"), c, operator, p,
                decimal(n,"liters"), decimal(n,"unitPrice"), quote, LocalDateTime.parse(string(n,"createdAt")), receipt);
            if (StandardBonusCalculator.money(t.getLiters().multiply(t.getUnitPrice())).compareTo(quote.getGross()) != 0)
                throw new FuelException("Сумма транзакции не соответствует цене");
            unique(ids,t.getId()); unique(receipts,receipt.getNumber());
            if (transactions.putIfAbsent(t.getRequestId(),t) != null) throw new FuelException("Повтор ID запроса");
        }
        return new State(station, customers, transactions, operator);
    }
    private static void unique(Set<String> set, String id) {
        if (!set.add(id)) throw new FuelException("Повтор идентификатора");
    }
    private static JsonNode array(JsonNode n,String k) {
        JsonNode v = n.required(k); if (!v.isArray()) throw new FuelException("Ожидался массив: " + k); return v;
    }
    private static String string(JsonNode n,String k) {
        JsonNode v = n.required(k); if (!v.isTextual() || v.textValue().isBlank()) throw new FuelException("Некорректное поле: " + k);
        return v.textValue();
    }
    private static int integer(JsonNode n,String k) {
        JsonNode v = n.required(k); if (!v.isIntegralNumber() || !v.canConvertToInt()) throw new FuelException("Некорректное число: " + k);
        return v.intValue();
    }
    private static BigDecimal decimal(JsonNode n,String k) {
        JsonNode v = n.required(k); if (!v.isNumber()) throw new FuelException("Некорректное число: " + k);
        return v.decimalValue();
    }
}
