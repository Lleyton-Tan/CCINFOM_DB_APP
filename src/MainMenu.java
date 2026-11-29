public class MainMenu {

    public void start(){

        Menu_Item_Table.createTable();

        while(true){

            System.out.println("\n --- MAIN MENU: RESTAURANT TABLES ---");
            System.out.println("[1] Menu Item Table");
            System.out.println("[2] Menu Item Ingredients Table");
            System.out.println("[3] Order Records");
            System.out.println("[4] Inventory Table");
            System.out.println("[5] Exit Application");

            int choice = Input.readInt("Choice: ");

            switch(choice){

                case 1:

                    new Menu_Item_Table().menu();

                    break;

                case 2:

                    new Menu_Item_Ingredients_Table().menu();

                    break;

                case 3:

                    new Order_Records_Table().menu();

                    break;

                case 4:

                    new Inventory_Table().menu();

                    break;


                case 5:

                    System.out.println("Thank you for using the Database!");

                    return;

                default:

                    System.out.println("Invalid choice!");
            }
        }
    }
}
