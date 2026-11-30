import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

public class Order_Records_Table {

    private static final String[] Status = {"Pending", "Completed", "Cancelled"};
    private static final String[] Payment = {"Cash", "Card", "E-Wallet"};

    private static final String ORDER_VIEW =
            "SELECT o.order_code, m.menu_item_name, o.table_number, o.quantity, "
            + "o.total_price, o.order_time, o.mode_of_payment, o.completion_status "
            + "FROM order_record o "
            + "JOIN menu_item m ON m.menu_item_code = o.menu_item_code";

    public void menu(){

        while(true){

            System.out.println("\n--- ORDER_RECORD ---");
            System.out.println("[1] Create New Order");
            System.out.println("[2] Update Existing Order");
            System.out.println("[3] Delete Existing Order");
            System.out.println("[4] Views Menu");
            System.out.println("[5] Reports");
            System.out.println("[6] Back To Main Menu");

            int choice = Input.readInt("Choice: ");

            switch(choice){

                case 1:

                    createRecord();

                    break;

                case 2:

                    updateRecord();

                    break;

                case 3:

                    deleteRecord();

                    break;

                case 4:

                    viewsMenu();

                    break;

                case 5:

                    reportsMenu();

                    break;

                case 6:

                    return;

                default:

                    System.out.println("Invalid choice!");
            }
        }
    }

    public static void createTable(){

        try(Connection con = DBConnections.getConnection();

            Statement st = con.createStatement()){

            st.executeUpdate("""
            CREATE TABLE IF NOT EXISTS order_record (
                order_code INT NOT NULL,
                menu_item_code INT NOT NULL,
                table_number INT NOT NULL,
                quantity INT NOT NULL CHECK (quantity > 0),
                total_price DECIMAL(10,2) NOT NULL,
                order_time DATETIME NOT NULL,
                mode_of_payment VARCHAR(50) NOT NULL DEFAULT 'Cash',
                completion_status ENUM('Pending', 'Completed', 'Cancelled') NOT NULL DEFAULT 'Pending',
                PRIMARY KEY (order_code, menu_item_code),
                FOREIGN KEY (menu_item_code) REFERENCES menu_item(menu_item_code)
            )
            """);

            // tables made by older versions of the app have no mode_of_payment column yet
            try(ResultSet rs = con.getMetaData().getColumns(con.getCatalog(), null, "order_record", "mode_of_payment")){

                if(!rs.next()){

                    st.executeUpdate("ALTER TABLE order_record "
                            + "ADD COLUMN mode_of_payment VARCHAR(50) NOT NULL DEFAULT 'Cash' AFTER order_time");
                }
            }
        }

        catch(SQLException e){

            System.out.println("Error on setting up order_record table: " + e.getMessage());
        }
    }

    // creates ONE order that can hold several menu items
    public void createRecord(){

        int tableNumber = readTableNumber("Table number: ");
        String payment = Input.readChoice("Mode of payment", Payment);

        show("SELECT * FROM menu_item");

        // every row of this order shares the same order time
        Timestamp orderTime = new Timestamp(System.currentTimeMillis());

        try(Connection con = DBConnections.getConnection()){

            // turns off auto-save so the whole order is saved with one commit()
            con.setAutoCommit(false);

            try{

                int nextCode;

                // asks MySQL for the highest order code currently in the table
                try(Statement st = con.createStatement();

                    ResultSet rs = st.executeQuery(
                            "SELECT COALESCE(MAX(order_code), 2000) FROM order_record")){

                    rs.next();

                    // reads that number and adds 1 -> 2001, 2002
                    nextCode = rs.getInt(1) + 1;
                }

                int lines = 0;

                while(true){

                    int itemCode = Input.readInt("Menu item code: ");
                    int quantity = Input.readInt("Quantity: ");

                    if(quantity <= 0){

                        System.out.println("Quantity must be at least 1.");
                    }
                    else if(addLine(con, nextCode, tableNumber, itemCode, quantity, orderTime, payment)){

                        lines++;
                    }

                    if(!Input.readLine("Add another menu item to this order? (y/n): ").equalsIgnoreCase("y")){

                        break;
                    }
                }

                // an order with no valid items is not saved
                if(lines == 0){

                    con.rollback();

                    System.out.println("No items were added. Order cancelled.");

                    return;
                }

                con.commit();

                System.out.println("Order created. Order code: " + nextCode);
            }
            catch(SQLException e){

                con.rollback();

                System.out.println("Error: " + e.getMessage());
            }
        }
        catch(SQLException e){

            System.out.println("Error: " + e.getMessage());
        }
    }

    // inserts one menu item row of an order, returns false if the item cannot be added
    private boolean addLine(Connection con, int orderCode, int tableNumber,
                            int itemCode, int quantity, Timestamp orderTime, String payment) throws SQLException{

        BigDecimal price;

        // looks up the current price and checks that the item can be ordered
        try(PreparedStatement ps = con.prepareStatement(
                "SELECT menu_item_price, availability_status FROM menu_item WHERE menu_item_code = ?")){

            ps.setInt(1, itemCode);

            try(ResultSet rs = ps.executeQuery()){

                if(!rs.next()){

                    System.out.println("No menu item with code " + itemCode + ".");

                    return false;
                }

                if(!rs.getString("availability_status").equals("Available")){

                    System.out.println("Menu item " + itemCode + " is unavailable.");

                    return false;
                }

                price = rs.getBigDecimal("menu_item_price");
            }
        }

        String sql = "INSERT INTO order_record (order_code, menu_item_code, table_number, "
                + "quantity, total_price, order_time, mode_of_payment) VALUES (?, ?, ?, ?, ?, ?, ?)";

        try(PreparedStatement ps = con.prepareStatement(sql)){

            ps.setInt(1, orderCode);
            ps.setInt(2, itemCode);
            ps.setInt(3, tableNumber);
            ps.setInt(4, quantity);
            // total price = the price at the time of the order * quantity
            ps.setBigDecimal(5, price.multiply(BigDecimal.valueOf(quantity)));
            ps.setTimestamp(6, orderTime);
            ps.setString(7, payment);

            ps.executeUpdate();

            return true;
        }
        catch(SQLIntegrityConstraintViolationException e){

            // same (order_code, menu_item_code) twice
            System.out.println("Menu item " + itemCode + " is already in this order.");

            return false;
        }
    }

    // updates an order: table number and status for the whole order, quantity for one menu item
    public void updateRecord(){

        String code = String.valueOf(Input.readInt("Order code to update: "));
        System.out.println("\nLeave a field blank and press Enter to keep its current value.");

        String tableNumber = readOptionalWholeNumber("New table number: ");
        String payment = Input.readOptionalChoice("New mode of payment", Payment);
        String status = Input.readOptionalChoice("New completion status", Status);

        // table number, payment and status belong to the whole order, so every row of the order is updated
        int rows = update("UPDATE order_record SET "
                + "table_number = COALESCE(NULLIF(?, ''), table_number), "
                + "mode_of_payment = COALESCE(NULLIF(?, ''), mode_of_payment), "
                + "completion_status = COALESCE(NULLIF(?, ''), completion_status) "
                + "WHERE order_code = ?",
                tableNumber, payment, status, code);

        if(rows == 0){

            System.out.println("No record found!");

            return;
        }

        if(rows < 0){

            return;
        }

        System.out.println("Order updated!");

        if(Input.readLine("Change the quantity of a menu item in this order? (y/n): ").equalsIgnoreCase("y")){

            String itemCode = String.valueOf(Input.readInt("Menu item code: "));
            int quantity = Input.readInt("New quantity: ");

            if(quantity <= 0){

                System.out.println("Quantity must be at least 1.");

                return;
            }

            // MySQL applies SET left to right, so total_price is recomputed from the OLD quantity
            // first (keeps the price the customer was charged), then quantity is changed
            int lineRows = update("UPDATE order_record SET "
                    + "total_price = total_price / quantity * ?, quantity = ? "
                    + "WHERE order_code = ? AND menu_item_code = ?",
                    String.valueOf(quantity), String.valueOf(quantity), code, itemCode);

            if(lineRows > 0){

                System.out.println("Quantity updated!");
            }
            else if(lineRows == 0){

                System.out.println("That menu item is not in this order.");
            }
        }
    }

    // removes one menu item from an order, or the whole order
    public void deleteRecord(){

        String code = String.valueOf(Input.readInt("Order code: "));
        String item = Input.readLine("Menu item code to remove (leave blank to delete the whole order): ");

        if(!item.isEmpty() && !item.matches("\\d+")){

            System.out.println("Invalid menu item code!");

            return;
        }

        String target = item.isEmpty() ? "the whole of order " + code
                                       : "menu item " + item + " from order " + code;

        if(!Input.readLine("Delete " + target + "? (y/n): ").equalsIgnoreCase("y")){

            System.out.println("Cancelling deletion of record");

            return;
        }

        int rows;

        if(item.isEmpty()){

            rows = update("DELETE FROM order_record WHERE order_code = ?", code);
        }
        else{

            rows = update("DELETE FROM order_record WHERE order_code = ? AND menu_item_code = ?", code, item);
        }

        if(rows > 0){

            System.out.println("Deleted " + rows + " record(s).");
        }
        else if(rows == 0){

            System.out.println("No record found!");
        }
    }

    // shows the possible views for the table
    public void viewsMenu(){

        while(true){

            System.out.println("\n--- ORDER_RECORD VIEWS ---");
            System.out.println("[1] All Records");
            System.out.println("[2] Tables With The Most Orders");
            System.out.println("[3] View By Order Time");
            System.out.println("[4] View By Completion Status");
            System.out.println("[5] View By Mode Of Payment");
            System.out.println("[6] Back");

            int choice = Input.readInt("Choice: ");

            switch(choice){

                case 1:

                    show(ORDER_VIEW + " ORDER BY o.order_code, o.menu_item_code");

                    break;

                case 2:

                    // COUNT(DISTINCT order_code) because one order has one row per menu item
                    show("SELECT table_number, COUNT(DISTINCT order_code) AS number_of_orders "
                            + "FROM order_record GROUP BY table_number "
                            + "ORDER BY number_of_orders DESC");

                    break;

                case 3: {

                    String from = readDate("From date (YYYY-MM-DD): ");
                    String to = readDate("To date (YYYY-MM-DD): ");

                    if(LocalDate.parse(from).isAfter(LocalDate.parse(to))){

                        System.out.println("The From date cannot be after the To date.");

                        break;
                    }

                    show(ORDER_VIEW + " WHERE o.order_time >= ? "
                            + "AND o.order_time < DATE_ADD(?, INTERVAL 1 DAY) "
                            + "ORDER BY o.order_time", from, to);

                    break;
                }

                case 4: {

                    String choiceStatus = Input.readChoice("Status", Status);

                    show(ORDER_VIEW + " WHERE o.completion_status = ? ORDER BY o.order_time", choiceStatus);

                    break;
                }

                case 5: {

                    String choicePayment = Input.readChoice("Mode of payment", Payment);

                    show(ORDER_VIEW + " WHERE o.mode_of_payment = ? ORDER BY o.order_time", choicePayment);

                    break;
                }

                case 6:

                    return;

                default:

                    System.out.println("Invalid choice!");
            }
        }
    }

    // Order Record Sales Report: total sales and number of orders processed
    public void reportsMenu(){

        while(true){

            System.out.println("\n--- ORDER RECORD SALES REPORT ---");
            System.out.println("[1] Monthly Sales");
            System.out.println("[2] Yearly Sales");
            System.out.println("[3] Back");

            int choice = Input.readInt("Choice: ");

            switch(choice){

                case 1: {

                    String year = String.valueOf(Input.readInt("Year (e.g. 2026): "));
                    int month = Input.readInt("Month (1-12): ");

                    if(month < 1 || month > 12){

                        System.out.println("Invalid month!");

                        break;
                    }

                    show("SELECT COUNT(DISTINCT order_code) AS orders_processed, "
                            + "COALESCE(SUM(total_price), 0) AS total_sales "
                            + "FROM order_record WHERE completion_status = 'Completed' "
                            + "AND YEAR(order_time) = ? AND MONTH(order_time) = ?",
                            year, String.valueOf(month));

                    break;
                }

                case 2: {

                    String year = String.valueOf(Input.readInt("Year (e.g. 2026): "));

                    show("SELECT COUNT(DISTINCT order_code) AS orders_processed, "
                            + "COALESCE(SUM(total_price), 0) AS total_sales "
                            + "FROM order_record WHERE completion_status = 'Completed' "
                            + "AND YEAR(order_time) = ?", year);

                    break;
                }

                case 3:

                    return;

                default:

                    System.out.println("Invalid choice!");
            }
        }
    }

    // keeps asking until the input is blank or a whole number
    private String readOptionalWholeNumber(String prompt){

        while(true){

            String value = Input.readLine(prompt);

            if(value.isEmpty() || (value.matches("\\d{1,9}") && Integer.parseInt(value) > 0)){

                return value;
            }

            System.out.println("Enter a whole number greater than 0, or leave blank.");
        }
    }

    // keeps asking until the table number is at least 1
    private int readTableNumber(String prompt){

        while(true){

            int value = Input.readInt(prompt);

            if(value > 0){

                return value;
            }

            System.out.println("Table number must be at least 1.");
        }
    }

    // keeps asking until the input is a valid date
    private String readDate(String prompt){

        while(true){

            String value = Input.readRequired(prompt);

            try{

                LocalDate.parse(value);

                return value;
            }
            catch(DateTimeParseException e){

                System.out.println("Use the format YYYY-MM-DD.");
            }
        }
    }

    // runs insert, update, and delete. blank values are replaced as NULL
    // returns the number of rows changed
    private int update(String sql, String... params){

        try(Connection con = DBConnections.getConnection();

            PreparedStatement ps = con.prepareStatement(sql)){

            // Fills each ? in order (position numbers start at 1)
            for(int i = 0; i < params.length; i++){

                // A blank value becomes NULL
                if(params[i].isEmpty()){

                    ps.setNull(i + 1, Types.VARCHAR);
                }
                else{

                    ps.setString(i + 1, params[i]);
                }
            }

            //runs the command and returns how many rows it affected
            return ps.executeUpdate();
        }
        catch(SQLException e){

            System.out.println("Error: " + e.getMessage());

            return -1;
        }
    }

    // runs a SELECT statement and prints the result as a table
    private void show(String sql, String... params){

        try(Connection con = DBConnections.getConnection();

            PreparedStatement ps = con.prepareStatement(sql)){

            // Fills each ? with the values passed in
            for(int i = 0; i < params.length; i++){

                ps.setString(i + 1, params[i]);
            }

            // runs the SELECT rs holds the rows that came back
            try(ResultSet rs = ps.executeQuery()){

                // metadata is the info about the result (column names and number of columns)
                ResultSetMetaData md = rs.getMetaData();

                int cols = md.getColumnCount();

                System.out.println();

                // prints the column names as a header, each padded to 22 characters wide
                for(int i = 1; i <= cols; i++){

                    System.out.printf("%-22s", md.getColumnLabel(i));
                }

                // prints a divider
                System.out.println("\n" + "-".repeat(22 * cols));

                int rows = 0;

                // rs.next() moves to the next row
                while(rs.next()){

                    // Prints every column of this row
                    for(int i = 1; i <= cols; i++){

                        String value = rs.getString(i);

                        if(value == null){
                            value = "-";
                        }
                        else if(value.length() > 20){

                            value = value.substring(0, 17) + "...";
                        }

                        System.out.printf("%-22s", value);
                    }

                    System.out.println();

                    rows++;
                }

                // prints how many rows were found
                System.out.println("(" + rows + " rows)");
            }
        }

        catch(SQLException e){

            System.out.println("Error: " + e.getMessage());
        }
    }
}