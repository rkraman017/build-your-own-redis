
package rediss;

import java.io.OutputStream;
import java.io.InputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

public class RespClient {

    private static void sendCommand(
            OutputStream output, String... args) throws Exception {

        StringBuilder request = new StringBuilder();
        request.append("*").append(args.length).append("\r\n");

        for (String arg : args) {
            byte[] data = arg.getBytes(StandardCharsets.UTF_8);

            request.append("$").append(data.length).append("\r\n");
            request.append(arg).append("\r\n");
        }

        output.write(request.toString().getBytes(StandardCharsets.UTF_8));
        output.flush();
    }

    public static void main(String[] args) {

        try (Socket socket = new Socket("localhost", 6380);
             Scanner scanner = new Scanner(System.in)) {

            OutputStream output = socket.getOutputStream();
            InputStream input = socket.getInputStream();

            System.out.println("RESP Client Connected");

            sendCommand(output, "AUTH", "mypassword");
            System.out.println("AUTH Response: " +
                    new String(input.readNBytes(5), StandardCharsets.UTF_8));

            while (true) {
                System.out.print("RESP> ");

                String line = scanner.nextLine().trim();

                if (line.equalsIgnoreCase("EXIT")) {
                    break;
                }

                String[] parts = line.split("\\s+");

                sendCommand(output, parts);

                // Basic response reader for this initial test
                StringBuilder response = new StringBuilder();
                int ch;

                while ((ch = input.read()) != -1) {
                    response.append((char) ch);

                    if (ch == '\n') {
                        break;
                    }
                }

                System.out.println(response.toString().trim());
            }

        } catch (Exception e) {
            System.out.println("Client Error: " + e.getMessage());
        }
    }
}
