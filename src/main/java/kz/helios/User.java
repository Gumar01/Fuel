package kz.helios;

public abstract class User {
    private final String userId;
    private final String name;
    protected User(String userId, String name) {
        if (userId == null || userId.isBlank() || name == null || name.isBlank())
            throw new FuelException("ID и имя обязательны");
        this.userId = userId; this.name = name.trim();
    }
    public String getId() { return userId; }
    public String getName() { return name; }
    public abstract String getRole();
}

final class Customer extends User {
    private LoyaltyCard card;
    Customer(String id, String name) { super(id, name); }
    @Override public String getRole() { return "Клиент"; }
    public LoyaltyCard getCard() { return card; }
    void attachCard(LoyaltyCard card) {
        if (this.card != null || card == null) throw new FuelException("Карта уже существует или недействительна");
        this.card = card;
    }
}

final class Operator extends User {
    Operator(String id, String name) { super(id, name); }
    @Override public String getRole() { return "Оператор"; }
}

final class Admin extends User {
    Admin(String id, String name) { super(id, name); }
    @Override public String getRole() { return "Администратор"; }
}
