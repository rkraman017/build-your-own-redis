
package rediss;

import java.io.*;
import java.net.Socket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public class StressTest {

    private static final String HOST = "localhost";
    private static final int PORT = 6380;
    private static final String PASSWORD = "mypassword";

    private static final int CLIENTS = 2;
    private static final int OPERATIONS = 1000;

    private static final CountDownLatch ready =
            new CountDownLatch(CLIENTS);

    private static final CountDownLatch start =
            new CountDownLatch(1);

    private static final AtomicInteger errors =
            new AtomicInteger(0);

    public static void main(String[] args) throws Exception {

        System.out.println("Starting INCR Stress Test...");

        // Reset counter before test
        try (Socket socket = new Socket(HOST, PORT);
             BufferedReader input = new BufferedReader(
                     new InputStreamReader(socket.getInputStream()));
             PrintWriter output = new PrintWriter(
                     socket.getOutputStream(), true)) {

            output.println("AUTH " + PASSWORD);
            System.out.println("AUTH: " + input.readLine());

            output.println("SET counter 0");
            System.out.println("SET: " + input.readLine());
        }

        Thread[] clients = new Thread[CLIENTS];

        long startTime = System.currentTimeMillis();

        // Start both clients
        for (int i = 0; i < CLIENTS; i++) {

            final int clientId = i + 1;

            clients[i] = new Thread(() -> {

                try (Socket socket = new Socket(HOST, PORT);
                     BufferedReader input = new BufferedReader(
                             new InputStreamReader(socket.getInputStream()));
                     PrintWriter output = new PrintWriter(
                             socket.getOutputStream(), true)) {

                    output.println("AUTH " + PASSWORD);

                    String authResponse = input.readLine();

                    if (!"OK".equals(authResponse)) {
                        errors.incrementAndGet();
                        return;
                    }

                    System.out.println(
                            "Client " + clientId + " connected."
                    );

                    // Wait until both clients are ready
                    ready.countDown();
                    start.await();

                    // Execute 1000 INCR commands
                    for (int j = 0; j < OPERATIONS; j++) {

                        output.println("INCR counter");

                        String response = input.readLine();

                        if (response == null
                                || response.startsWith("Error")
                                || response.startsWith("WRONGTYPE")) {

                            errors.incrementAndGet();
                        }
                    }

                    System.out.println(
                            "Client " + clientId + " completed."
                    );

                } catch (Exception e) {

                    errors.incrementAndGet();
                    System.out.println(
                            "Client " + clientId + " error: "
                                    + e.getMessage()
                    );

                } finally {
                    ready.countDown();
                }

            });

            clients[i].start();
        }

        // Wait until both clients are ready
        ready.await();

        // Release both clients together
        start.countDown();

        for (Thread client : clients) {
            client.join();
        }

        long endTime = System.currentTimeMillis();

        // Verify final counter
        try (Socket socket = new Socket(HOST, PORT);
             BufferedReader input = new BufferedReader(
                     new InputStreamReader(socket.getInputStream()));
             PrintWriter output = new PrintWriter(
                     socket.getOutputStream(), true)) {

            output.println("AUTH " + PASSWORD);
            input.readLine();

            output.println("GET counter");

            String result = input.readLine();

            long actual = Long.parseLong(result);

            long expected = (long) CLIENTS * OPERATIONS;

            System.out.println("\n========== TEST RESULT ==========");
            System.out.println("Clients: " + CLIENTS);
            System.out.println("Operations per client: " + OPERATIONS);
            System.out.println("Expected value: " + expected);
            System.out.println("Actual value: " + actual);
            System.out.println("Errors: " + errors.get());
            System.out.println(
                    "Time: " + (endTime - startTime) + " ms"
            );

            if (actual == expected && errors.get() == 0) {
                System.out.println("RESULT: PASS");
            } else {
                System.out.println("RESULT: FAIL");
            }
        }
    }
}
