package kz.helios;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

enum FuelType { AI92, AI95, DIESEL, LPG }

public final class Station {
    private final String stationId, name, address;
    private final List<Pump> pumps;
    public Station(String stationId, String name, String address, List<Pump> pumps) {
        if (stationId == null || stationId.isBlank() || name == null || name.isBlank() ||
            address == null || address.isBlank() || pumps == null || pumps.isEmpty())
            throw new FuelException("Некорректная станция");
        this.stationId = stationId; this.name = name; this.address = address;
        this.pumps = new ArrayList<>(pumps);
        if (this.pumps.stream().map(Pump::getId).distinct().count() != this.pumps.size())
            throw new FuelException("Повтор ID колонки");
    }
    public String getId() { return stationId; }
    public String getName() { return name; }
    public String getAddress() { return address; }
    public List<Pump> getPumps() { return List.copyOf(pumps); }
    public Pump findPump(String id) {
        return pumps.stream().filter(p -> p.getId().equals(id)).findFirst()
            .orElseThrow(() -> new FuelException("Колонка не найдена"));
    }
}

final class Pump {
    private final String pumpId;
    private final FuelType fuelType;
    private BigDecimal pricePerLiter, availableLiters;
    private boolean active;
    Pump(String id, FuelType type, BigDecimal price, BigDecimal stock, boolean active) {
        if (id == null || id.isBlank() || type == null || stock == null || stock.signum() < 0)
            throw new FuelException("Некорректные данные колонки");
        this.pumpId = id; this.fuelType = type;
        this.availableLiters = stock; this.active = active; updatePrice(price);
    }
    public String getId() { return pumpId; }
    public FuelType getFuelType() { return fuelType; }
    public BigDecimal getPricePerLiter() { return pricePerLiter; }
    public BigDecimal getAvailableLiters() { return availableLiters; }
    public boolean isActive() { return active; }
    public boolean checkAvailable(BigDecimal liters) {
        return active && liters != null && liters.signum() > 0 &&
            liters.stripTrailingZeros().scale() <= 3 && availableLiters.compareTo(liters) >= 0;
    }
    public void dispense(BigDecimal liters) {
        if (!checkAvailable(liters)) throw new FuelException("Некорректный объем, колонка отключена или мало топлива");
        availableLiters = availableLiters.subtract(liters);
    }
    public void updatePrice(BigDecimal price) {
        if (price == null || price.signum() <= 0 || price.stripTrailingZeros().scale() > 2)
            throw new FuelException("Цена должна быть положительной, не более двух знаков после запятой");
        pricePerLiter = price;
    }
    public void restock(BigDecimal liters) {
        if (liters == null || liters.signum() <= 0 || liters.stripTrailingZeros().scale() > 3)
            throw new FuelException("Введите положительный объем с точностью до 0.001 л");
        availableLiters = availableLiters.add(liters);
    }
    public void setActive(boolean active) { this.active = active; }
}
