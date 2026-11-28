import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Menu_Item_Ingredients_Table {

    private static final String[] StockStatus = {"In Stock", "Low Stock", "Out of Stock"};

    // "Low Stock" means the inventory can make fewer than this many servings
    private static final BigDecimal LOW_STOCK_SERVINGS = new BigDecimal("5");

    // Shared SELECT: joins the two other tables so names can be shown instead of only codes
    private static final String SELECT_ALL =
            "SELECT mii.menu_item_ingredient_code, mii.menu_item_code, m.name, "
            + "mii.ingredient_code, i.ingredient_name, mii.quantity_required, mii.unit_of_measure, "
            + "i.quantity_in_stock, i.unit_measure, i.expiry_date "
            + "FROM menu_item_ingredient mii "
            + "JOIN menu_item m ON m.menu_item_code = mii.menu_item_code "
            + "JOIN inventory i ON i.ingredient_code = mii.ingredient_code ";

    private static final String ORDER_BY_ITEM = "ORDER BY m.name, i.ingredient_name";

    // One joined row
    private record Row(int code, int menuItemCode, String menuItemName, int ingredientCode,
                       String ingredientName, BigDecimal required, String unit,
                       BigDecimal stock, String stockUnit, LocalDate expiry) {}

    public void menu(){

        while(true){

            System.out.println("\n--- MENU_ITEM_INGREDIENTS ---");
            System.out.println("[1] Create New Record");
            System.out.println("[2] Update Existing Record");
            System.out.println("[3] Delete Existing Record");
            System.out.println("[4] Views Menu");
            System.out.println("[5] Reports");
            System.out.println("[6] Back To Main Menu");

            int choice = Input.readInt("Choice: ");

            switch(choice){
                case 1: createRecord(); break;
                case 2: updateRecord(); break;
                case 3: deleteRecord(); break;
                case 4: viewsMenu(); break;
                case 5: reportsMenu(); break;
                case 6: return;
                default: System.out.println("Invalid choice!");
            }
        }
    }

    // ---------------------------------------------------------------- CREATE

    public void createRecord(){

        try (Connection con = DBConnections.getConnection()) {

            showMenuItems(con);
            int menuItemCode = Input.readInt("Menu item code: ");

            if(!exists(con, "SELECT 1 FROM menu_item WHERE menu_item_code = ?", menuItemCode)){
                System.out.println("No menu item has that code.");
                return;
            }

            showIngredients(con);
            int ingredientCode = Input.readInt("Ingredient code: ");

            // the unit is copied from inventory so that the quantities can be compared
            String unit = inventoryUnit(con, ingredientCode);

            if(unit == null){
                System.out.println("No ingredient with a unit of measure has that code.");
                return;
            }

            BigDecimal quantity = readQuantity("Quantity required per serving (in " + unit + "): ");

            // next code: 1001, 1002, ...
            int nextCode;

            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT COALESCE(MAX(menu_item_ingredient_code), 1000) FROM menu_item_ingredient")) {
                rs.next();
                nextCode = rs.getInt(1) + 1;
            }

            String sql = "INSERT INTO menu_item_ingredient (menu_item_ingredient_code, menu_item_code, "
                    + "ingredient_code, quantity_required, unit_of_measure) VALUES (?, ?, ?, ?, ?)";

            try (PreparedStatement ps = con.prepareStatement(sql)) {

                ps.setInt(1, nextCode);
                ps.setInt(2, menuItemCode);
                ps.setInt(3, ingredientCode);
                ps.setBigDecimal(4, quantity);
                ps.setString(5, unit);
                ps.executeUpdate();

                System.out.println("Record created. Menu item ingredient code: " + nextCode);
            }
        }
        catch (SQLIntegrityConstraintViolationException e){
            System.out.println("Could not save. This menu item may already list that ingredient. ("
                    + e.getMessage() + ")");
        }
        catch (SQLException e){
            System.out.println("Error: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- UPDATE

    public void updateRecord(){

        try (Connection con = DBConnections.getConnection()) {

            printRows(fetch(con, SELECT_ALL + ORDER_BY_ITEM));
            int code = Input.readInt("Code of the record to update: ");

            List<Row> found = fetch(con, SELECT_ALL + "WHERE mii.menu_item_ingredient_code = ?", code);

            if(found.isEmpty()){
                System.out.println("Record not found.");
                return;
            }

            Row old = found.get(0);
            System.out.println("Press Enter to keep the current value.");

            showMenuItems(con);
            int menuItemCode = readIntOrKeep("Menu item code", old.menuItemCode());

            if(!exists(con, "SELECT 1 FROM menu_item WHERE menu_item_code = ?", menuItemCode)){
                System.out.println("No menu item has that code. Nothing was changed.");
                return;
            }

            showIngredients(con);
            int ingredientCode = readIntOrKeep("Ingredient code", old.ingredientCode());
            String unit = inventoryUnit(con, ingredientCode);

            if(unit == null){
                System.out.println("No ingredient with a unit of measure has that code. Nothing was changed.");
                return;
            }

            // the old quantity can only be kept if the unit is still the same
            BigDecimal quantity;

            while(true){
                String s = Input.readLine("Quantity required in " + unit + " [" + old.required() + " "
                        + old.unit() + "]: ").trim();

                if(s.isEmpty() && unit.equalsIgnoreCase(old.unit())){
                    quantity = old.required();
                    break;
                }

                quantity = parseQuantity(s);
                if(quantity != null) break;

                System.out.println("Enter a number from 0.001 to 9999999.999, with up to 3 decimal places.");
            }

            String sql = "UPDATE menu_item_ingredient SET menu_item_code = ?, ingredient_code = ?, "
                    + "quantity_required = ?, unit_of_measure = ? WHERE menu_item_ingredient_code = ?";

            try (PreparedStatement ps = con.prepareStatement(sql)) {

                ps.setInt(1, menuItemCode);
                ps.setInt(2, ingredientCode);
                ps.setBigDecimal(3, quantity);
                ps.setString(4, unit);
                ps.setInt(5, code);
                ps.executeUpdate();

                System.out.println("Record updated.");
            }
        }
        catch (SQLIntegrityConstraintViolationException e){
            System.out.println("Could not save. This menu item may already list that ingredient. ("
                    + e.getMessage() + ")");
        }
        catch (SQLException e){
            System.out.println("Error: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- DELETE

    public void deleteRecord(){

        try (Connection con = DBConnections.getConnection()) {

            printRows(fetch(con, SELECT_ALL + ORDER_BY_ITEM));
            int code = Input.readInt("Code of the record to delete: ");

            List<Row> found = fetch(con, SELECT_ALL + "WHERE mii.menu_item_ingredient_code = ?", code);

            if(found.isEmpty()){
                System.out.println("Record not found.");
                return;
            }

            printRows(found);

            if(Input.readChoice("Delete this record?", "Yes", "No").equals("No")){
                System.out.println("Delete cancelled.");
                return;
            }

            try (PreparedStatement ps = con.prepareStatement(
                    "DELETE FROM menu_item_ingredient WHERE menu_item_ingredient_code = ?")) {

                ps.setInt(1, code);
                ps.executeUpdate();

                System.out.println("Record deleted.");
            }
        }
        catch (SQLException e){
            System.out.println("Error: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- VIEWS

    public void viewsMenu(){

        while(true){

            System.out.println("\n--- VIEW MENU ITEM INGREDIENTS ---");
            System.out.println("[1] By Menu Item");
            System.out.println("[2] By Ingredient Availability");
            System.out.println("[3] By Quantity Required");
            System.out.println("[4] Back");

            int choice = Input.readInt("Choice: ");

            switch(choice){
                case 1: viewByMenuItem(); break;
                case 2: viewByAvailability(); break;
                case 3: viewByQuantity(); break;
                case 4: return;
                default: System.out.println("Invalid choice!");
            }
        }
    }

    private void viewByMenuItem(){

        try (Connection con = DBConnections.getConnection()) {

            showMenuItems(con);
            int menuItemCode = Input.readInt("Menu item code: ");

            printRows(fetch(con, SELECT_ALL + "WHERE mii.menu_item_code = ? " + ORDER_BY_ITEM, menuItemCode));
        }
        catch (SQLException e){
            System.out.println("Error: " + e.getMessage());
        }
    }

    private void viewByAvailability(){

        String wanted = Input.readChoice("Ingredient availability", StockStatus);

        try (Connection con = DBConnections.getConnection()) {

            List<Row> matches = new ArrayList<>();

            for(Row r : fetch(con, SELECT_ALL + ORDER_BY_ITEM)){
                if(status(r, LocalDate.now()).startsWith(wanted)) matches.add(r);
            }

            printRows(matches);
        }
        catch (SQLException e){
            System.out.println("Error: " + e.getMessage());
        }
    }

    private void viewByQuantity(){

        BigDecimal min = new BigDecimal(Input.readDecimal("Minimum quantity required: "));
        BigDecimal max = new BigDecimal(Input.readDecimal("Maximum quantity required: "));

        if(min.compareTo(max) > 0){
            System.out.println("Minimum cannot be greater than maximum.");
            return;
        }

        try (Connection con = DBConnections.getConnection()) {

            printRows(fetch(con, SELECT_ALL + "WHERE mii.quantity_required BETWEEN ? AND ? "
                    + "ORDER BY mii.quantity_required, m.name", min, max));
        }
        catch (SQLException e){
            System.out.println("Error: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- REPORT

    // Menu Item Ingredient Availability Report: one section per day for 7 days
    public void reportsMenu(){

        LocalDate start;

        while(true){
            try{
                start = LocalDate.parse(Input.readRequired("Start date of the week (YYYY-MM-DD): ").trim());
                break;
            }
            catch (DateTimeParseException e){
                System.out.println("Please enter a valid date, e.g. 2026-11-30.");
            }
        }

        try (Connection con = DBConnections.getConnection()) {

            List<Row> rows = fetch(con, SELECT_ALL + ORDER_BY_ITEM);

            if(rows.isEmpty()){
                System.out.println("No ingredient records to report on.");
                return;
            }

            // group the ingredients under their menu item
            Map<Integer, List<Row>> byItem = new LinkedHashMap<>();

            for(Row r : rows){
                byItem.computeIfAbsent(r.menuItemCode(), k -> new ArrayList<>()).add(r);
            }

            System.out.println("\n=== MENU ITEM INGREDIENT AVAILABILITY REPORT ===");
            System.out.println("Week: " + start + " to " + start.plusDays(6));
            System.out.println("Based on CURRENT stock; expiry dates are checked for each day.");

            for(int d = 0; d < 7; d++){

                LocalDate day = start.plusDays(d);
                System.out.println("\n--- " + day + " (" + day.getDayOfWeek() + ") ---");

                for(List<Row> ingredients : byItem.values()){

                    String itemStatus = "AVAILABLE";
                    List<String> problems = new ArrayList<>();

                    for(Row r : ingredients){

                        String s = status(r, day);

                        if(s.equals("In Stock")) continue;

                        if(!s.equals("Low Stock")) itemStatus = "UNAVAILABLE";
                        else if(itemStatus.equals("AVAILABLE")) itemStatus = "AVAILABLE (LOW)";

                        problems.add("      * " + r.ingredientName() + ": " + s + " - has " + r.stock() + " "
                                + r.stockUnit() + ", needs " + r.required() + " " + r.unit() + " per serving");
                    }

                    System.out.println("  " + ingredients.get(0).menuItemName() + ": " + itemStatus);
                    problems.forEach(System.out::println);
                }
            }
        }
        catch (SQLException e){
            System.out.println("Error: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- HELPERS

    // Stock status of one ingredient on a given day
    private static String status(Row r, LocalDate day){

        if(r.expiry() != null && r.expiry().isBefore(day)) return "Out of Stock (expired)";

        if(!r.unit().equalsIgnoreCase(r.stockUnit())) return "Unit Mismatch";

        // not enough for even one serving
        if(r.stock() == null || r.stock().compareTo(r.required()) < 0) return "Out of Stock";

        if(r.stock().compareTo(r.required().multiply(LOW_STOCK_SERVINGS)) < 0) return "Low Stock";

        return "In Stock";
    }

    // Runs a SELECT_ALL based query; each value fills the next ?
    private List<Row> fetch(Connection con, String sql, Object... values) throws SQLException {

        List<Row> rows = new ArrayList<>();

        try (PreparedStatement ps = con.prepareStatement(sql)) {

            for(int i = 0; i < values.length; i++) ps.setObject(i + 1, values[i]);

            try (ResultSet rs = ps.executeQuery()) {

                while(rs.next()){

                    Date expiry = rs.getDate(10);

                    rows.add(new Row(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getInt(4),
                            rs.getString(5), rs.getBigDecimal(6), rs.getString(7), rs.getBigDecimal(8),
                            rs.getString(9), expiry == null ? null : expiry.toLocalDate()));
                }
            }
        }

        return rows;
    }

    private void printRows(List<Row> rows){

        if(rows.isEmpty()){
            System.out.println("No records found.");
            return;
        }

        System.out.printf("%n%-6s %-22s %-22s %10s %-8s %s%n",
                "Code", "Menu Item", "Ingredient", "Qty Req.", "Unit", "Availability");

        for(Row r : rows){
            System.out.printf("%-6d %-22s %-22s %10s %-8s %s%n", r.code(), r.menuItemName(),
                    r.ingredientName(), r.required(), r.unit(), status(r, LocalDate.now()));
        }
    }

    private void showMenuItems(Connection con) throws SQLException {

        System.out.println("\nMenu items:");
        showList(con, "SELECT menu_item_code, name FROM menu_item ORDER BY menu_item_code");
    }

    private void showIngredients(Connection con) throws SQLException {

        System.out.println("\nIngredients:");
        showList(con, "SELECT ingredient_code, ingredient_name FROM inventory ORDER BY ingredient_code");
    }

    private void showList(Connection con, String sql) throws SQLException {

        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            while(rs.next()) System.out.println("  " + rs.getInt(1) + " - " + rs.getString(2));
        }
    }

    private boolean exists(Connection con, String sql, int code) throws SQLException {

        try (PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, code);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    // Returns null if the ingredient does not exist or has no unit
    private String inventoryUnit(Connection con, int ingredientCode) throws SQLException {

        try (PreparedStatement ps = con.prepareStatement(
                "SELECT unit_measure FROM inventory WHERE ingredient_code = ?")) {

            ps.setInt(1, ingredientCode);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    // Returns null unless the text is a positive number that fits DECIMAL(10,3)
    private static BigDecimal parseQuantity(String s){

        try{
            BigDecimal q = new BigDecimal(s.trim());

            if(q.signum() > 0 && q.stripTrailingZeros().scale() <= 3
                    && q.compareTo(new BigDecimal("9999999.999")) <= 0) return q;
        }
        catch (NumberFormatException e){
            return null;
        }

        return null;
    }

    private BigDecimal readQuantity(String prompt){

        while(true){

            BigDecimal q = parseQuantity(Input.readLine(prompt));
            if(q != null) return q;

            System.out.println("Enter a number from 0.001 to 9999999.999, with up to 3 decimal places.");
        }
    }

    private int readIntOrKeep(String label, int current){

        while(true){

            String s = Input.readLine(label + " [" + current + "]: ").trim();

            if(s.isEmpty()) return current;

            try{
                return Integer.parseInt(s);
            }
            catch (NumberFormatException e){
                System.out.println("Please enter a number!");
            }
        }
    }
}
