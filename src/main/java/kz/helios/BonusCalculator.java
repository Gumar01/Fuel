package kz.helios;
import java.math.BigDecimal;
import java.math.RoundingMode;

public interface BonusCalculator {
    SaleQuote quote(BigDecimal liters, BigDecimal unitPrice, BigDecimal discountPerLiter,
                    int requestedPoints, int balance);
}

final class StandardBonusCalculator implements BonusCalculator {
    static BigDecimal money(BigDecimal n) { return n.setScale(2, RoundingMode.HALF_UP); }
    @Override public SaleQuote quote(BigDecimal liters, BigDecimal unitPrice, BigDecimal discountPerLiter,
                                    int requestedPoints, int balance) {
        if (liters == null || unitPrice == null || discountPerLiter == null ||
            liters.signum() <= 0 || liters.stripTrailingZeros().scale() > 3 ||
            unitPrice.signum() <= 0 || discountPerLiter.signum() < 0 || balance < 0)
            throw new FuelException("Некорректные параметры расчета");
        BigDecimal gross = money(liters.multiply(unitPrice));
        BigDecimal discount = money(liters.multiply(discountPerLiter)).min(gross);
        BigDecimal net = gross.subtract(discount);
        BigDecimal max = net.multiply(new BigDecimal("0.30")).setScale(0, RoundingMode.DOWN)
            .min(BigDecimal.valueOf(balance));
        if (requestedPoints < 0 || BigDecimal.valueOf(requestedPoints).compareTo(max) > 0)
            throw new FuelException("Превышен баланс или лимит списания 30%");
        BigDecimal cash = net.subtract(BigDecimal.valueOf(requestedPoints));
        BigDecimal points = cash.multiply(new BigDecimal("0.02")).setScale(0, RoundingMode.DOWN);
        if (points.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0)
            throw new FuelException("Слишком большая сумма операции");
        return new SaleQuote(gross, discount, requestedPoints, cash, points.intValueExact());
    }
}

final class SaleQuote {
    private final BigDecimal gross, discount, cash;
    private final int redeemed, earned;
    SaleQuote(BigDecimal gross, BigDecimal discount, int redeemed, BigDecimal cash, int earned) {
        if (gross == null || discount == null || cash == null || gross.signum() < 0 ||
            discount.signum() < 0 || redeemed < 0 || earned < 0 || cash.signum() < 0 ||
            gross.subtract(discount).subtract(BigDecimal.valueOf(redeemed)).compareTo(cash) != 0)
            throw new FuelException("Некорректный расчет");
        this.gross=gross; this.discount=discount; this.redeemed=redeemed; this.cash=cash; this.earned=earned;
    }
    public BigDecimal getGross() { return gross; }
    public BigDecimal getDiscount() { return discount; }
    public int getRedeemed() { return redeemed; }
    public BigDecimal getCash() { return cash; }
    public int getEarned() { return earned; }
    @Override public String toString() {
        return "Стоимость: " + gross + " тг | Скидка: " + discount + " тг | Списано: " +
            redeemed + " | К оплате: " + cash + " тг | Начислено: " + earned;
    }
}
