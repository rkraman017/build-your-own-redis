
package rediss;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.Scanner;

public class client {

    public static void main(String[] args) throws Exception {

        try (
                Socket socket = new Socket("localhost", 6380);
                Scanner scanner = new Scanner(System.in);
                BufferedReader input = new BufferedReader(
                        new InputStreamReader(socket.getInputStream()));
                PrintWriter output = new PrintWriter(
                        socket.getOutputStream(), true)
        ) {

            System.out.println("Connected to Java Redis!");
            System.out.println("Enter commands: PING, SET, GET, DEL");
            System.out.println("Type EXIT to close connection.");

            while (true) {

                System.out.print("redis> ");

                String command = scanner.nextLine();

                if (command.equalsIgnoreCase("EXIT")) {
                    break;
                }

                output.println(command);

                String response;

                if (command.equalsIgnoreCase("KEYS")
                        || command.startsWith("MGET ")
                        || command.startsWith("LRANGE ")) {

                    while ((response = input.readLine()) != null) {

                        if (response.equals("END")) {
                            break;
                        }

                        System.out.println(response);
                    }

                } else {

                    response = input.readLine();

                    if (response == null) {
                        break;
                    }

                    System.out.println(response);
                }
            }
        }
    }
}
