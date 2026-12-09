package kz.helios;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.math.BigDecimal;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class FuelServiceTest {
    @TempDir Path dir;
    private BigDecimal n(String s) { return new BigDecimal(s); }
    private void eq(String expected, BigDecimal actual) {
        assertEquals(0, n(expected).compareTo(actual));
    }
    @Test void researchExample() {
        SaleQuote q = new StandardBonusCalculator().quote(n("20"), n("250"), n("2"), 300, 500);
        eq("5000", q.getGross()); eq("40", q.getDiscount()); eq("4660", q.getCash());
        assertEquals(93, q.getEarned());
    }
    @Test void rejectsBonusLimit() {
        BonusCalculator c = new StandardBonusCalculator();
        assertThrows(FuelException.class, () -> c.quote(n("4"), n("250"), n("0"), 301, 1000));
        assertThrows(FuelException.class, () -> c.quote(n("4"), n("250"), n("0"), 101, 100));
    }
    @Test void saleAndRestart() {
        Path file = dir.resolve("state.json");
        FuelService s = new FuelService(file);
        Customer c = s.registerCustomer("Тест");
        s.issueCard(c);
        Pump p = s.getStation().findPump("P1");
        s.sell("r1", s.getOperator(), c, p, n("20"), 0, true);
        assertEquals(99, s.findCustomer(c.getId()).getCard().getBalance());
        s.sell("r2", s.getOperator(), c, p, n("10"), 50, true);
        eq("970", s.getStation().findPump("P1").getAvailableLiters());
        assertEquals(97, s.findCustomer(c.getId()).getCard().getBalance());
        s.changePrice(new Admin("A1","Admin"), "P1", n("300"));
        FuelService restarted = new FuelService(file);
        eq("250", restarted.findTransaction("r1").getUnitPrice());
        eq("4960", restarted.findTransaction("r1").getTotalPaid());
        eq("970", restarted.getStation().findPump("P1").getAvailableLiters());
        assertEquals(2, restarted.getHistory(c.getId()).size());
        assertEquals(97, restarted.findCustomer(c.getId()).getCard().getBalance());
        assertEquals(s.findTransaction("r1").getReceipt().getNumber(), restarted.findTransaction("r1").getReceipt().getNumber());
    }
    @Test void canceledAndDuplicateSale() {
        FuelService s = new FuelService(dir.resolve("state.json"));
        Customer c = s.registerCustomer("Тест");
        Pump p = s.getStation().findPump("P1");
        assertThrows(FuelException.class, () -> s.sell("x", s.getOperator(), c, p, n("20"), 0, false));
        eq("1000", s.getStation().findPump("P1").getAvailableLiters());
        assertTrue(s.getHistory(c.getId()).isEmpty());
        s.sell("x", s.getOperator(), c, p, n("20"), 0, true);
        assertThrows(FuelException.class, () -> s.sell("x", s.getOperator(), c, p, n("20"), 0, true));
        eq("980", s.getStation().findPump("P1").getAvailableLiters());
        assertEquals(0, s.findTransaction("x").getQuote().getEarned());
    }
    @Test void invalidRequestsAndAccess() {
        FuelService s = new FuelService(dir.resolve("state.json"));
        Customer c = s.registerCustomer("Тест"); Pump p = s.getStation().findPump("P1");
        for (String liters : new String[]{"0","-1","1001","0.0001"})
            assertThrows(FuelException.class, () -> s.preview(c,p,n(liters),0));
        assertThrows(FuelException.class, () -> s.preview(c,p,n("1"),1));
        assertThrows(FuelException.class, () -> s.changePrice(c,"P1",n("300")));
        s.issueCard(c);
        assertThrows(FuelException.class, () -> s.issueCard(c));
        s.setPumpActive(new Admin("A1","Admin"),"P1",false);
        assertThrows(FuelException.class, () -> s.preview(c,p,n("1"),0));
    }
    @Test void failedSaveDoesNotChangeState() throws Exception {
        Path file = dir.resolve("state.json");
        FuelService s = new FuelService(file);
        Customer c = s.registerCustomer("Тест"); s.issueCard(c);
        Files.delete(file); Files.createDirectory(file);
        Files.writeString(file.resolve("blocker"), "test");
        assertThrows(FuelException.class, () -> s.sell("x",s.getOperator(),c,s.getStation().findPump("P1"),n("20"),0,true));
        eq("1000", s.getStation().findPump("P1").getAvailableLiters());
        assertEquals(0, s.findCustomer(c.getId()).getCard().getBalance());
        assertTrue(s.getHistory(c.getId()).isEmpty());
    }
    @Test void corruptJsonIsNotOverwritten() throws Exception {
        Path file = dir.resolve("bad.json");
        Files.writeString(file, "{not valid");
        assertThrows(FuelException.class, () -> new FuelService(file));
        assertEquals("{not valid", Files.readString(file));
    }
}
