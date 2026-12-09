package kz.helios;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.nio.file.Path;

public final class FuelService {
    private final BonusCalculator calculator;
    private final JsonStore store;
    private Station station;
    private Map<String, Customer> customers;
    private Map<String, Transaction> transactions;
    private Operator operator;

    public FuelService(Path file) { this(file, new StandardBonusCalculator()); }
    public FuelService(Path file, BonusCalculator calculator) {
        this.calculator = Objects.requireNonNull(calculator);
        store = new JsonStore(file);
        apply(store.load());
    }
    private void apply(JsonStore.State s) {
        station = s.station(); customers = s.customers();
        transactions = s.transactions(); operator = s.operator();
    }
    private JsonStore.State snapshot() {
        return new JsonStore.State(station, customers, transactions, operator);
    }
    private JsonStore.State copy() { return store.copy(snapshot()); }
    private void persist(JsonStore.State next) { store.save(next); apply(next); }
    public Station getStation() { return station; }
    public Operator getOperator() { return operator; }
    public List<Customer> getCustomers() {
        return customers.values().stream().sorted(Comparator.comparing(User::getId)).toList();
    }
    public Customer findCustomer(String id) {
        Customer c = customers.get(id);
        if (c == null) throw new FuelException("Клиент не найден");
        return c;
    }
    public Customer registerCustomer(String name) {
        JsonStore.State next = copy();
        Customer c = new Customer(UUID.randomUUID().toString(), name);
        next.customers().put(c.getId(), c);
        persist(next);
        return c;
    }
    public LoyaltyCard issueCard(Customer customer) {
        if (customer == null) throw new FuelException("Клиент не выбран");
        JsonStore.State next = copy();
        Customer c = next.customers().get(customer.getId());
        if (c == null) throw new FuelException("Клиент не найден");
        LoyaltyCard card = new LoyaltyCard(UUID.randomUUID().toString(), 0, new BigDecimal("2"));
        c.attachCard(card);
        persist(next);
        return card;
    }
    public SaleQuote preview(Customer customer, Pump pump, BigDecimal liters, int requestedPoints) {
        if (customer == null || pump == null) throw new FuelException("Выберите клиента и колонку");
        Customer c = findCustomer(customer.getId());
        Pump p = station.findPump(pump.getId());
        if (!p.checkAvailable(liters)) throw new FuelException("Некорректный объем, колонка отключена или мало топлива");
        LoyaltyCard card = c.getCard();
        if (card == null) {
            if (requestedPoints != 0) throw new FuelException("У клиента нет карты");
            BigDecimal gross = StandardBonusCalculator.money(liters.multiply(p.getPricePerLiter()));
            return new SaleQuote(gross, BigDecimal.ZERO.setScale(2), 0, gross, 0);
        }
        return calculator.quote(liters, p.getPricePerLiter(), card.getDiscountPerLiter(),
                requestedPoints, card.getBalance());
    }
    public Receipt sell(String requestId, Operator operator, Customer customer, Pump pump,
                        BigDecimal liters, int requestedPoints, boolean paymentConfirmed) {
        if (requestId == null || requestId.isBlank()) throw new FuelException("Укажите ID запроса");
        if (transactions.containsKey(requestId)) throw new FuelException("Запрос уже выполнен");
        if (operator == null || !this.operator.getId().equals(operator.getId()))
            throw new FuelException("Неизвестный оператор");
        SaleQuote quote = preview(customer, pump, liters, requestedPoints);
        if (!paymentConfirmed) throw new FuelException("Оплата не подтверждена; операция отменена");
        return commitSale(requestId, customer, pump, liters, quote);
    }
    // Все изменения производятся на копии. При ошибке записи исходные объекты не меняются.
    private Receipt commitSale(String requestId, Customer customer, Pump pump, BigDecimal liters, SaleQuote quote) {
        JsonStore.State next = copy();
        Customer c = next.customers().get(customer.getId());
        Pump p = next.station().findPump(pump.getId());
        p.dispense(liters);
        if (c.getCard() != null) {
            c.getCard().redeem(quote.getRedeemed());
            c.getCard().credit(quote.getEarned());
        }
        LocalDateTime now = LocalDateTime.now();
        Receipt receipt = new Receipt(UUID.randomUUID().toString(), now);
        Transaction t = new Transaction(UUID.randomUUID().toString(), requestId, c,
            next.operator(), p, liters, p.getPricePerLiter(), quote, now, receipt);
        next.transactions().put(requestId, t);
        persist(next);
        return receipt;
    }
    public List<Transaction> getHistory(String customerId) {
        findCustomer(customerId);
        return transactions.values().stream().filter(t -> t.getCustomer().getId().equals(customerId))
            .sorted(Comparator.comparing(Transaction::getCreatedAt)).toList();
    }
    public Transaction findTransaction(String requestId) {
        Transaction t = transactions.get(requestId);
        if (t == null) throw new FuelException("Операция не найдена");
        return t;
    }
    private void requireAdmin(User actor) {
        if (!(actor instanceof Admin)) throw new FuelException("Доступ только администратору");
    }
    public List<Transaction> getAllHistory(User actor) {
        requireAdmin(actor);
        return transactions.values().stream().sorted(Comparator.comparing(Transaction::getCreatedAt)).toList();
    }
    public void changePrice(User actor, String pumpId, BigDecimal price) {
        requireAdmin(actor); JsonStore.State next = copy();
        next.station().findPump(pumpId).updatePrice(price); persist(next);
    }
    public void restock(User actor, String pumpId, BigDecimal liters) {
        requireAdmin(actor); JsonStore.State next = copy();
        next.station().findPump(pumpId).restock(liters); persist(next);
    }
    public void setPumpActive(User actor, String pumpId, boolean active) {
        requireAdmin(actor); JsonStore.State next = copy();
        next.station().findPump(pumpId).setActive(active); persist(next);
    }
}
