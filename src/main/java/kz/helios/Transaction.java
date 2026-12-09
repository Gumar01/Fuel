package kz.helios;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class Transaction {
    private final String transactionId, requestId;
    private final Customer customer;
    private final Operator operator;
    private final Pump pump;
    private final BigDecimal liters, unitPrice;
    private final SaleQuote quote;
    private final LocalDateTime createdAt;
    private final Receipt receipt;
    Transaction(String transactionId, String requestId, Customer customer, Operator operator, Pump pump,
                BigDecimal liters, BigDecimal unitPrice, SaleQuote quote, LocalDateTime createdAt, Receipt receipt) {
        if (transactionId == null || transactionId.isBlank() || requestId == null || requestId.isBlank() ||
            customer == null || operator == null || pump == null || liters == null || liters.signum() <= 0 ||
            unitPrice == null || unitPrice.signum() <= 0 || quote == null || createdAt == null || receipt == null)
            throw new FuelException("Некорректная транзакция");
        this.transactionId=transactionId; this.requestId=requestId; this.customer=customer;
        this.operator=operator; this.pump=pump; this.liters=liters; this.unitPrice=unitPrice;
        this.quote=quote; this.createdAt=createdAt; this.receipt=receipt;
    }
    public String getId() { return transactionId; }
    public String getRequestId() { return requestId; }
    public Customer getCustomer() { return customer; }
    public Operator getOperator() { return operator; }
    public Pump getPump() { return pump; }
    public BigDecimal getLiters() { return liters; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public SaleQuote getQuote() { return quote; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public BigDecimal getTotalPaid() { return quote.getCash(); }
    public Receipt getReceipt() { return receipt; }
}

final class Receipt {
    private final String receiptNumber;
    private final LocalDateTime issuedAt;
    Receipt(String number, LocalDateTime time) {
        if (number == null || number.isBlank() || time == null) throw new FuelException("Некорректный чек");
        this.receiptNumber=number; this.issuedAt=time;
    }
    public String getNumber() { return receiptNumber; }
    public LocalDateTime getIssuedAt() { return issuedAt; }
    public String format(Transaction t) {
        return "=== HELIOS | УЧЕБНЫЙ ЧЕК ===\nНомер: " + receiptNumber + "\nДата: " + issuedAt +
            "\nКлиент: " + t.getCustomer().getName() + "\nОператор: " + t.getOperator().getName() +
            "\nКолонка: " + t.getPump().getId() + " / " + t.getPump().getFuelType() +
            "\nОбъем: " + t.getLiters() + " л | Цена: " + t.getUnitPrice() + " тг/л\n" +
            t.getQuote() + "\nНе является фискальным чеком.\n============================";
    }
}
