package kz.helios;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

public final class Main {
    private final Scanner in = new Scanner(System.in);
    private final FuelService service;
    private final Admin admin = new Admin("A1", "Администратор");
    Main(FuelService service) { this.service = service; }

    public static void main(String[] args) {
        try {
            new Main(new FuelService(Path.of(args.length > 0 ? args[0] : "data/state.json"))).run();
        } catch (FuelException e) { System.err.println("Ошибка запуска: " + e.getMessage()); }
    }
    private String ask(String text) {
        System.out.print(text + ": ");
        return in.nextLine().trim();
    }
    private BigDecimal decimal(String text) { return new BigDecimal(ask(text).replace(',', '.')); }
    private int integer(String text) { return Integer.parseInt(ask(text)); }
    private boolean confirm(String text) { return ask(text + " (да/нет)").equalsIgnoreCase("да"); }
    private void run() {
        System.out.println("HELIOS FUEL — учебная система АЗС");
        while (true) {
            try {
                switch (ask("\nРоль: 1 — клиент, 2 — оператор, 3 — администратор, 0 — выход")) {
                    case "1" -> clientMenu();
                    case "2" -> operatorMenu();
                    case "3" -> adminMenu();
                    case "0" -> { System.out.println("До свидания!"); return; }
                    default -> System.out.println("Неизвестная команда");
                }
            } catch (NoSuchElementException e) { return; }
              catch (FuelException | IllegalArgumentException e) { System.out.println("Ошибка: " + e.getMessage()); }
        }
    }
    private void menu(String title, Consumer<String> action) {
        while (true) {
            String choice = ask(title);
            if (choice.equals("0")) return;
            try { action.accept(choice); }
            catch (FuelException | IllegalArgumentException e) { System.out.println("Ошибка: " + e.getMessage()); }
        }
    }
    private void prices(boolean all) {
        System.out.println(service.getStation().getName());
        for (Pump p : service.getStation().getPumps()) {
            if (all || p.isActive()) System.out.printf("%s | %s | %s тг/л | остаток %s л | %s%n",
                p.getId(), p.getFuelType(), p.getPricePerLiter(), p.getAvailableLiters(),
                p.isActive() ? "активна" : "отключена");
        }
    }
    private Customer chooseCustomer() {
        List<Customer> list = service.getCustomers();
        if (list.isEmpty()) throw new FuelException("Сначала зарегистрируйте клиента");
        for (int i = 0; i < list.size(); i++) System.out.println((i + 1) + ". " + list.get(i).getName());
        int index = integer("Номер клиента") - 1;
        if (index < 0 || index >= list.size()) throw new FuelException("Клиент не найден");
        return list.get(index);
    }
    private void balance(Customer c) {
        LoyaltyCard card = service.findCustomer(c.getId()).getCard();
        if (card == null) System.out.println("Бонусной карты нет");
        else System.out.println("Карта: " + card.getCardNumber() + " | Баланс: " + card.getBalance() + " | Скидка: " + card.getDiscountPerLiter() + " тг/л");
    }
    private void history(List<Transaction> list) {
        if (list.isEmpty()) System.out.println("История пуста");
        else for (Transaction t : list) System.out.println(t.getReceipt().format(t));
    }
    private void clientMenu() {
        menu("\nКлиент: 1 — цены, 2 — карта и баланс, 3 — история и чеки, 0 — назад", choice -> {
            switch (choice) {
                case "1" -> prices(false);
                case "2" -> balance(chooseCustomer());
                case "3" -> history(service.getHistory(chooseCustomer().getId()));
                default -> System.out.println("Неизвестная команда");
            }
        });
    }
    private void operatorMenu() {
        menu("\nОператор: 1 — регистрация, 2 — выдача карты, 3 — продажа, 4 — цены, 0 — назад", choice -> {
            switch (choice) {
                case "1" -> System.out.println("Клиент создан: " + service.registerCustomer(ask("Имя")).getId());
                case "2" -> System.out.println("Карта создана: " + service.issueCard(chooseCustomer()).getCardNumber());
                case "3" -> sale();
                case "4" -> prices(false);
                default -> System.out.println("Неизвестная команда");
            }
        });
    }
    private void sale() {
        Customer c = chooseCustomer();
        prices(false);
        Pump p = service.getStation().findPump(ask("ID колонки (например P1)"));
        BigDecimal liters = decimal("Количество литров");
        balance(c);
        int points = c.getCard() == null ? 0 : integer("Списать бонусов");
        System.out.println(service.preview(c, p, liters, points));
        boolean paid = confirm("Подтвердить условную оплату");
        String id = UUID.randomUUID().toString();
        Receipt receipt = service.sell(id, service.getOperator(), c, p, liters, points, paid);
        System.out.println(receipt.format(service.findTransaction(id)));
        balance(c);
    }
    private void adminMenu() {
        menu("\nАдминистратор: 1 — колонки, 2 — новая цена, 3 — пополнить запас, 4 — статус колонки, 5 — все чеки, 0 — назад", choice -> {
            switch (choice) {
                case "1" -> prices(true);
                case "2" -> { service.changePrice(admin, ask("ID колонки"), decimal("Новая цена")); System.out.println("Цена сохранена"); }
                case "3" -> { service.restock(admin, ask("ID колонки"), decimal("Добавить литров")); System.out.println("Запас обновлен"); }
                case "4" -> { service.setPumpActive(admin, ask("ID колонки"), confirm("Включить колонку")); System.out.println("Статус сохранен"); }
                case "5" -> history(service.getAllHistory(admin));
                default -> System.out.println("Неизвестная команда");
            }
        });
    }
}
