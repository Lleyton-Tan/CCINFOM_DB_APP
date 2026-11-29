import java.sql.Connection;
import java.sql.SQLException;

public class Main {

    void main(){

        try (Connection conn = DBConnections.getConnection()) {

            System.out.println("DB Connected!");

            // create empty tables first (MENU_ITEM and INVENTORY must come before this one)
            new Menu_Item_Ingredients_Table().createTable();

            new MainMenu().start();

        } catch (SQLException e) {
            e.printStackTrace();
        }

    }
}
