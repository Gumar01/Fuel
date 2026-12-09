package kz.helios;
import java.math.BigDecimal;

public final class LoyaltyCard {
    private final String cardNumber;
    private int balance;
    private final BigDecimal discountPerLiter;
    public LoyaltyCard(String number, int balance, BigDecimal discount) {
        if (number == null || number.isBlank() || balance < 0 || discount == null || discount.signum() < 0)
            throw new FuelException("Некорректная бонусная карта");
        this.cardNumber = number; this.balance = balance; this.discountPerLiter = discount;
    }
    public String getCardNumber() { return cardNumber; }
    public int getBalance() { return balance; }
    public BigDecimal getDiscountPerLiter() { return discountPerLiter; }
    public void redeem(int points) {
        if (points < 0 || points > balance) throw new FuelException("Недостаточно бонусов");
        balance -= points;
    }
    public void credit(int points) {
        if (points < 0 || points > Integer.MAX_VALUE - balance) throw new FuelException("Недопустимое начисление");
        balance += points;
    }
}
