import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;



//inventory table managing operations, reports, and views
public class Inventory_Table {
    private static final String[] CATEGORIES = {
        "Dairy", "Frozen", "Canned/Boxed", "Vegetables", "Poultry", "Condiments", "Seasoning"
    };

    private static final String SELECT_ALL =
            "SELECT ingredient_code, ingredient_name, unit_measure, category, " + "description, quantity_in_stock, price, expiry_date, branch_name " + "FROM inventory ";

    private record Row(
            int code, //primary key, ingredient code
            String name,
            String unitMeasure,
            String category,
            String description,
            BigDecimal quantityInStock,
            BigDecimal price,
            LocalDate expiryDate,
            String branchName) {}

//initialize inventory_table
    public static void createTable(){
        String sql = "CREATE TABLE IF NOT EXISTS inventory (" +
                    "ingredient_code INT PRIMARY KEY," +
                    "ingredient_name VARCHAR(50) NOT NULL,"+
                    "unit_measure VARCHAR(20) NOT NULL,"+
                    "category VARCHAR(50) NOT NULL,"+
                    "description VARCHAR(300) NULL,"+
                    "quantity_in_stock DECIMAL(10,3) NOT NULL,"+
                    "price DECIMAL(10,2) NOT NULL,"+
                    "expiry_date DATE NULL, "+
                    "branch_name VARCHAR(50) NOT NULL)";

        try (Connection con = DBConnections.getConnection();
             Statement st = con.createStatement()) {
            st.executeUpdate(sql);
        } catch (SQLException e) {
            System.out.println("Error creating table: " + e.getMessage());
        }
    }



    // display menu
    public void menu() {
        while (true) {
            System.out.println("\n--- INVENTORY ---");
            System.out.println("[1] Create New Record");
            System.out.println("[2] Update Existing Record");
            System.out.println("[3] Delete Existing Record");
            System.out.println("[4] Views Menu");
            System.out.println("[5] Reports");
            System.out.println("[6] Back To Main Menu");

            int choice = Input.readInt("Choice: ");

            // Route to the chosen method
            switch(choice) {
                case 1: createRecord(); //add new ingredient
                break;
                case 2: updateRecord(); //edit ingredient
                break;
                case 3: deleteRecord(); //delete ingredient
                break;
                case 4: viewsMenu(); //display sorted views menu
                break;
                case 5: reportsMenu(); //display reports menu
                break;
                case 6:
                return;
                default: System.out.println("[Invalid] Please choose a number from 1-6.");
            }
        }
    }

    public void createRecord() {
        String name = Input.readRequired("Ingredient Name: ");
        String unitMeasure = Input.readRequired("Unit measure: ");
        String category = Input.readChoice("Category", CATEGORIES);
        String description = Input.readLine("Description (optional): ").trim(); //trim spaces
        BigDecimal quantity = readQuantity("Quantity in Stock: ", false);
        BigDecimal price = readPriceOrKeep("Price", null);
        LocalDate expiryDate = readDateOrNull("Expiry date (YYYY-MM-DD): ");
        String branchName = Input.readRequired("Branch name: ");

        try (Connection con = DBConnections.getConnection()) { //open connection to mysql
            int nextCode;
            try (Statement st = con.createStatement(); //query highest existing ingredient code starting at 1000 if table is empty
                ResultSet rs = st.executeQuery(
                    "SELECT COALESCE(MAX(ingredient_code), 1000) FROM inventory")) {
                // move cursor to the first result row
                rs.next();
                // generate next code
                nextCode = rs.getInt(1) + 1;
            }

            // parameterize INSERT to prevent SQL injection
            String sql = "INSERT INTO inventory (ingredient_code, ingredient_name, unit_measure, " + "category, description, quantity_in_stock, price, expiry_date, branch_name) " + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";

            //prepare sql statement
            try(PreparedStatement ps = con.prepareStatement(sql)) {
                // connect ingredient_code to parameter 1...
                ps.setInt(1, nextCode);
                ps.setString(2, name);
                ps.setString(3, unitMeasure);
                ps.setString(4, category);

                if (description.isEmpty()) ps.setNull(5, Types.VARCHAR); //set desc to null if blank, else bind the string
                else ps.setString(5, description);

                ps.setBigDecimal(6, quantity);
                ps.setBigDecimal(7, price);

                if (expiryDate == null) ps.setNull(8, Types.DATE); //set exp.date to null if blank, else convert local date to java sql date.
                else ps.setDate(8, Date.valueOf(expiryDate));
                ps.setString(9, branchName);

                //execute INSERT statement
                ps.executeUpdate();

                System.out.println("Record created. Ingredient code: " + nextCode);
            }
        }catch (SQLException e) {//if database has an error
            System.out.println("Error: " + e.getMessage());
        }
    }

    public void updateRecord() {
        try (Connection con = DBConnections.getConnection()) {

            //show inventory rows
            printRows(fetch(con, SELECT_ALL + "ORDER BY ingredient_code"));
            int code = Input.readInt("Enter ingredient code to update: ");
            List<Row> found = fetch(con, SELECT_ALL + "WHERE ingredient_code = ?", code); //search for ingredient to update

            if (found.isEmpty()) {
                System.out.println("Ingredient not found.");
                return;
            }

            Row old = found.get(0); //get existing row vals
            System.out.println("Press Enter key to keep the current value.");
            String name = readStringOrKeep("Ingredient name", old.name());
            String unitMeasure = readStringOrKeep("Unit measure", old.unitMeasure());
            String category = readChoiceOrKeep("Category", old.category(), CATEGORIES);

            String currentDesc = old.description() == null ? "" : old.description(); //format curr. desc. for display
            String descInput = Input.readLine("Description [" + currentDesc + "]: ");
            String description = descInput.isEmpty() ? old.description() : descInput.trim(); //keep old desc., otherwise use trimmed new input

            BigDecimal quantity = readQuantityOrKeep("Quantity in stock", old.quantityInStock(), false);
            BigDecimal price = readPriceOrKeep("Price", old.price());
            LocalDate expiryDate = readDateOrKeep("Expiry date (YYYY-MM-DD)", old.expiryDate());
            String branchName = readStringOrKeep("Branch name", old.branchName());

            //parameterized UPDATE statement 
            String sql = "UPDATE inventory SET ingredient_name = ?, unit_measure = ?, category = ?, " + "description = ?, quantity_in_stock = ?, price = ?, expiry_date = ?, branch_name = ? " + "WHERE ingredient_code = ?";

            //prepare and execute UPDATE
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, name);//set new ingredient_name...
                ps.setString(2, unitMeasure);
                ps.setString(3, category);

                if (description == null || description.isEmpty()) ps.setNull(4, Types.VARCHAR); //set desc to SQL NULL if empty, else bind the string
                else ps.setString(4, description);
                ps.setBigDecimal(5, quantity);
                ps.setBigDecimal(6, price);

                if (expiryDate == null) ps.setNull(7, Types.DATE); //set exp.date to SQL NULL, else convert localdate to sqldate
                else ps.setDate(7, Date.valueOf(expiryDate));

                ps.setString(8, branchName);
                ps.setInt(9, code);//match WHERE ingredient code

                ps.executeUpdate();
            }

            //menu_item_ingredient keeps its own copy of the ingredient name (per the ERD), so keep it in sync
            try (PreparedStatement ps = con.prepareStatement(
                    "UPDATE menu_item_ingredient SET ingredient_name = ? WHERE ingredient_code = ?")) {
                ps.setString(1, name);
                ps.setInt(2, code);
                ps.executeUpdate();
            }
            System.out.println("Record updated.");
        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    public void deleteRecord() {

        //open connection 
        try (Connection con = DBConnections.getConnection()) {

            //display all inventory records
            printRows(fetch(con, SELECT_ALL + "ORDER BY ingredient_code"));
            int code = Input.readInt("Ingredient code to delete: ");

            //get matching record
            List<Row> found = fetch(con, SELECT_ALL + "WHERE ingredient_code = ?", code);
            if (found.isEmpty()) {
                System.out.println("Ingredient not found.");
                return;
            }

            //display record to be deleted
            printRows(found);

            if (!Input.readLine("Delete this ingredient? (y/n): ").equalsIgnoreCase("y")) {
                System.out.println("Delete cancelled.");
                return;
            }

            //prepare and run DELETE
            try (PreparedStatement ps = con.prepareStatement(
                    "DELETE FROM inventory WHERE ingredient_code = ?")) {
                ps.setInt(1, code);//bind ingredient code
                ps.executeUpdate();
                System.out.println("Record deleted.");
            }
        } catch (SQLIntegrityConstraintViolationException e) {
            //find foreign key errors if menu_item_ingredient still references this ingredient
            System.out.println("Cannot delete: this ingredient is still used in menu item ingredients. Remove those records first.");
        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }
    //display Views submenu for filtering/sorting inventory
    public void viewsMenu() {
        while (true) {
            System.out.println("\n--- VIEW INVENTORY ---");
            System.out.println("[1] By Category");
            System.out.println("[2] By Quantity");
            System.out.println("[3] By Price");
            System.out.println("[4] By Expiry Date");
            System.out.println("[5] Back");

            int choice = Input.readInt("Choice: ");

            switch (choice) {
                case 1: viewByCategoryInStock();
                break;
                case 2: viewByQuantityInStock();
                break;
                case 3: viewByPrice();
                break;
                case 4: viewByExpiryDate();
                break;
                case 5:
                return;
                default: System.out.println("[Invalid] Please choose a number from 1-5.");
            }
        }
    }

    private void viewByCategoryInStock() {
        String category = Input.readChoice("Category", CATEGORIES);
        try (Connection con = DBConnections.getConnection()) { //open connection
            // query ingredients matching the category
            String sql = SELECT_ALL + "WHERE LOWER(category) = LOWER(?) AND quantity_in_stock > 0 " + "ORDER BY ingredient_name";
            // execute query and print formatted table
            printRows(fetch(con, sql, category));
        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }
    private void viewByQuantityInStock() {
        System.out.println("[1] Specific Quantity");
        System.out.println("[2] Filter by Range");
        int choice = Input.readInt("Option: ");
        try (Connection con = DBConnections.getConnection()) {
            if(choice == 1) {
                BigDecimal targetQuantity = readQuantity("Quantity in stock: ", false);
                String sql = SELECT_ALL + "WHERE quantity_in_stock = ? ORDER BY ingredient_name";
                printRows(fetch(con, sql, targetQuantity)); //perform query
            } else if (choice == 2) {
                BigDecimal min = readQuantity("Minimum quantity: ", false);
                BigDecimal max = readQuantity("Maximum quantity: ", false);
                if (min.compareTo(max) > 0) {
                    System.out.println("The minimum value cannot be greater than maximum value.");
                    return;
                }
                String sql = SELECT_ALL + "WHERE quantity_in_stock BETWEEN ? AND ? " + "ORDER BY quantity_in_stock, ingredient_name";
                printRows(fetch(con, sql, min, max)); //execute query
            } 
            else {
                System.out.println("[Invalid] Please choose a number from 1-2.");
            }
        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    private void viewByPrice() {
        System.out.println("[1] Specific Price");
        System.out.println("[2] Filter by Price Range");
        int choice = Input.readInt("Option: ");
        try (Connection con = DBConnections.getConnection()) {
            if (choice == 1) {
                BigDecimal targetPrice = new BigDecimal(Input.readDecimal("Price: "));
                String sql = SELECT_ALL + "WHERE price = ? ORDER BY ingredient_name";
                printRows(fetch(con, sql, targetPrice)); //execute query
            } else if (choice == 2) {
                BigDecimal min = new BigDecimal(Input.readDecimal("Minimum price: "));
                BigDecimal max = new BigDecimal(Input.readDecimal("Maximum price: "));

                if (min.compareTo(max) > 0) {
                    System.out.println("Minimum cannot be greater than maximum.");
                    return;
                }

                String sql = SELECT_ALL + "WHERE price BETWEEN ? AND ? ORDER BY price ASC, ingredient_name";
                printRows(fetch(con, sql, min, max));
            } 
            else {
                System.out.println("[Invalid] Please choose a number from 1-2.");
            }
        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    private void viewByExpiryDate() {
        System.out.println("[1] Expiring on or before a Date");
        System.out.println("[2] Sort Soonest to Latest Expiry");
        int choice = Input.readInt("Option: ");
        try (Connection con = DBConnections.getConnection()) {
            if (choice == 1) {
                LocalDate cutoff = readDateRequired("Please show ingredients expiring on or before (YYYY-MM-DD): ");
                printRows(fetch(con, SELECT_ALL + "WHERE expiry_date IS NOT NULL AND expiry_date <= ? " + "ORDER BY expiry_date ASC, ingredient_name",
                    Date.valueOf(cutoff)));
            } else if (choice == 2) {
                //sort by expiry date in ascending order, place NULL expiry dates at the bottom
                printRows(fetch(con, SELECT_ALL + "ORDER BY (expiry_date IS NULL), expiry_date ASC, ingredient_name"));
            } else {
                System.out.println("[Invalid] Please choose a number from 1-2.");
            }
        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    public void reportsMenu() {
        while (true) {
            System.out.println("\n--- INVENTORY REPORTS ---");
            System.out.println("[1] Inventory Summary by Category (stock, prices, expiry)");
            System.out.println("[2] List of Ingredients per Branch for a Month");
            System.out.println("[3] Back");

            int choice = Input.readInt("Choice: ");

            switch (choice) {
                case 1: inventorySummaryReport();
                break;
                case 2: listIngredientsPerBranchForMonth();
                break;
                case 3:
                return;
                default: System.out.println("[Invalid] Please choose a number from 1-3.");
            }
        }
    }

    //Inventory Management report: totals per category based on stock, prices and expiry dates
    private void inventorySummaryReport() {
        String sql = "SELECT category, "
                + "COUNT(*) AS ingredients, "
                + "SUM(quantity_in_stock > 0) AS in_stock, "
                + "SUM(quantity_in_stock = 0) AS out_of_stock, "
                + "SUM(quantity_in_stock) AS total_stock, "
                + "SUM(quantity_in_stock * price) AS stock_value, "
                + "AVG(price) AS avg_price, "
                + "SUM(expiry_date < CURDATE()) AS expired, "
                + "SUM(expiry_date BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 7 DAY)) AS expiring_7_days "
                + "FROM inventory GROUP BY category WITH ROLLUP";

        try (Connection con = DBConnections.getConnection();
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            System.out.println("\n=== INVENTORY SUMMARY REPORT (as of " + LocalDate.now() + ") ===");
            System.out.printf("%-14s %6s %8s %8s %14s %14s %10s %8s %10s%n",
                    "Category", "Items", "In Stock", "Out", "Total Stock", "Stock Value", "Avg Price", "Expired", "Exp. 7d");

            int rows = 0;
            while (rs.next()) {
                String category = rs.getString("category");
                if (category == null) {
                    System.out.println("-".repeat(100));
                    category = "ALL";
                }
                System.out.printf("%-14s %6d %8d %8d %14s %14s %10s %8d %10d%n",
                        truncate(category, 14),
                        rs.getInt("ingredients"),
                        rs.getInt("in_stock"),
                        rs.getInt("out_of_stock"),
                        rs.getBigDecimal("total_stock"),
                        money(rs.getBigDecimal("stock_value")),
                        money(rs.getBigDecimal("avg_price")),
                        rs.getInt("expired"),
                        rs.getInt("expiring_7_days"));
                rows++;
            }

            if (rows == 0) System.out.println("No ingredients in inventory.");
            System.out.println("Note: total stock adds up quantities across different units of measure.");
        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    private static String money(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    // display list of ingredients for a branch and month (YYYY-MM)
    private void listIngredientsPerBranchForMonth() {
        String branch = Input.readRequired("Branch name: ").trim();
        YearMonth targetMonth = readYearMonth("Month (YYYY-MM): ");
        LocalDate startOfMonth = targetMonth.atDay(1); //calculate first day of that month

        try (Connection con = DBConnections.getConnection()) {
            String sql = SELECT_ALL + "WHERE LOWER(branch_name) = LOWER(?) " + "AND (expiry_date IS NULL OR expiry_date >= ?) " + "ORDER BY category, ingredient_name";
            //ingredients that were still usable at some point in the month (not expired before it started)
            List<Row> rows = fetch(con, sql, branch, Date.valueOf(startOfMonth));

            //report header
            System.out.println("\n=== INGREDIENTS REPORT: " + branch.toUpperCase() + " (" + targetMonth + ") ===");
            printRows(rows); //print matching ingredient rows
        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }
//helpers

    //execute a SELECT query w/ optional parameters and maps each result row into a Row record
    private List<Row> fetch(Connection con, String sql, Object... values) throws SQLException {
        List<Row> rows = new ArrayList<>(); //list to hold fetched rows
        try (PreparedStatement ps = con.prepareStatement(sql)) { //prepare sql statement

            for (int i = 0; i < values.length; i++) {  //bind each param value to its placeholder
                ps.setObject(i + 1, values[i]);
            }

            try (ResultSet rs = ps.executeQuery()) { //perform query
                while (rs.next()) {
                    Date exp = rs.getDate("expiry_date"); 

                    rows.add(new Row( //construct a Row record and add to the list
                            rs.getInt("ingredient_code"),
                            rs.getString("ingredient_name"),
                            rs.getString("unit_measure"),
                            rs.getString("category"),
                            rs.getString("description"),
                            rs.getBigDecimal("quantity_in_stock"),
                            rs.getBigDecimal("price"),
                            exp == null ? null : exp.toLocalDate(), //if non-null convert SQL date to local
                            rs.getString("branch_name")
                    ));
                }
            }
        }

  
        return rows; //return populated rows
    }

    private void printRows(List<Row> rows) { //print table of row records

        if (rows.isEmpty()) {
            System.out.println("No records found.");
            return;
        }

        //print column headers
        System.out.printf("%n%-6s %-20s %-7s %-14s %10s %9s %-12s %-14s %-22s%n",
                "Code", "Name", "Unit", "Category", "Stock", "Price", "Expiry", "Branch", "Description");

        for (Row r : rows) { //loop through rows and print columns
            // null == "-"
            String desc = r.description() == null ? "-" : r.description();
            if (desc.length() > 22) desc = desc.substring(0, 19) + "..."; //shorten descriptions

            //print table row
            System.out.printf("%-6d %-20s %-7s %-14s %10s %9s %-12s %-14s %-22s%n",
                    r.code(),
                    truncate(r.name(), 20),
                    truncate(r.unitMeasure(), 7),
                    truncate(r.category(), 14),
                    r.quantityInStock(),
                    r.price(),
                    r.expiryDate() == null ? "N/A" : r.expiryDate().toString(),
                    truncate(r.branchName(), 14),desc);
        }
    }

    //truncate string so column alignment does not break
    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "~";
    }

    //checks that a text is a valid DECIMAL(10,3) number; returns null if invalid
    private static BigDecimal parseQuantity(String s, boolean positiveOnly) {
        try {
            BigDecimal q = new BigDecimal(s.trim()); //parse trimmed string into BigDecimal
            boolean validSign = positiveOnly ? q.signum() > 0 : q.signum() >= 0; //check > 0 (if positiveOnly) or >= 0 otherwise
            // ensure max 3 decimal places & fits within DECIMAL(10,3)
            if (validSign && q.stripTrailingZeros().scale() <= 3
                    && q.compareTo(new BigDecimal("9999999.999")) <= 0) {
                return q;
            }
        } catch (NumberFormatException ignored) {
            // input not valid
        }
        return null;
    }

    //prompts until the user enters a valid quantity
    private BigDecimal readQuantity(String prompt, boolean positiveOnly) {
        while (true) {
            //parse the user's input
            BigDecimal q = parseQuantity(Input.readLine(prompt), positiveOnly);
            if (q != null) return q;
            System.out.println(positiveOnly
                    ? "Please input a positive number up to 9999999.999 (max 3 decimal places)."
                    : "Please input a non-negative number up to 9999999.999 (max 3 decimal places).");
        }
    }

    //prompts until the user enters a valid YYYY-MM-DD date
    private static LocalDate readDateRequired(String prompt) {
        while (true) {
            try {
                //parse required date string
                return LocalDate.parse(Input.readRequired(prompt).trim());
            } catch (DateTimeParseException e) {
                System.out.println("Invalid date. Please use YYYY-MM-DD format.");
            }
        }
    }

    // prompts for a YYYY-MM-DD date returning null if the user presses Enter
    private static LocalDate readDateOrNull(String prompt) {
        while (true) {
            String s = Input.readLine(prompt).trim();
            if (s.isEmpty()) return null; //if blank
            try {
                //parse date string
                return LocalDate.parse(s);
            } catch (DateTimeParseException e) {
                System.out.println("Invalid date. Please use YYYY-MM-DD format.");
            }
        }
    }

    //prompts until user enters a valid YYYY-MM year and month
    private static YearMonth readYearMonth(String prompt) {
        while (true) {
            String s = Input.readRequired(prompt).trim();
            try {
                return YearMonth.parse(s);
            } catch (DateTimeParseException e) {
                System.out.println("Invalid date. Please use YYYY-MM format.");
            }
        }
    }

    //prompts for a string, returning the current value if the user presses Enter
    private static String readStringOrKeep(String label, String current) {
        String s = Input.readLine(label + " [" + current + "]: ").trim();
        return s.isEmpty() ? current : s;
    }

    //prompts for a choice from options, returning the current value if Enter is pressed
    private static String readChoiceOrKeep(String label, String current, String[] options) {
        while (true) {
            String s = Input.readLine(label + " [" + current + "] " + java.util.Arrays.toString(options) + ": ").trim();
            if (s.isEmpty()) return current; //if empty keep current value
            for (String o : options) { //match input case-insensitively against allowed options
                if (o.equalsIgnoreCase(s)) return o;
            }
            System.out.println("Please choose one of: " + String.join(", ", options));
        }
    }

    //prompts for a quantity, returning the current value if Enter is pressed
    private static BigDecimal readQuantityOrKeep(String label, BigDecimal current, boolean positiveOnly) {
        while (true) {
            String s = Input.readLine(label + " [" + current + "]: ").trim();
            if (s.isEmpty()) return current; //if empty keep current value
            BigDecimal q = parseQuantity(s, positiveOnly); //validate new quantity
            if (q != null) return q;
            System.out.println("Invalid quantity.");
        }
    }

    //prompts for a price, returning the current value if Enter is pressed
    private static BigDecimal readPriceOrKeep(String label, BigDecimal current) {
        while (true) {
            String s = Input.readLine(current == null ? label + ": " : label + " [" + current + "]: ").trim();
            if (s.isEmpty()) {
                if (current != null) return current;//if empty keep current value
                System.out.println("This field cannot be empty.");
                continue;
            }
            try {
                //parse and validate non-negative price w/ up to 2 decimal places
                BigDecimal p = new BigDecimal(s);
                if (p.signum() >= 0 && p.scale() <= 2) return p;
                System.out.println("Price must be >= 0 with up to 2 decimal places.");
            } catch (NumberFormatException e) {
                System.out.println("Enter a valid price.");
            }
        }
    }

    //prompts for a date, keeping the current date on Enter or clearing it on "none"/"null"
    private static LocalDate readDateOrKeep(String label, LocalDate current) {
        while (true) {
            String currentStr = current == null ? "none" : current.toString();
            String s = Input.readLine(label + " [" + currentStr + "]: ").trim();
            if (s.isEmpty()) return current; //if empty keep current value
            //clear expiry date if user types "none" or "null"
            if (s.equalsIgnoreCase("null") || s.equalsIgnoreCase("none")) return null;
            try {
                return LocalDate.parse(s); //parse new date
            } catch (DateTimeParseException e) {
                System.out.println("Invalid date. Use YYYY-MM-DD format, 'none', or press Enter.");
            }
        }
    }
}