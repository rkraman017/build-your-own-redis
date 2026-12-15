
package rediss;

import java.io.*;
import java.net.Socket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public class ListStressTest {

    private static final String HOST = "localhost";
    private static final int PORT = 6380;
    private static final String PASSWORD = "mypassword";

    private static final int OPERATIONS = 1000;
    private static final String KEY = "stress_list";

    private static final CountDownLatch ready =
            new CountDownLatch(2);

    private static final CountDownLatch start =
            new CountDownLatch(1);

    private static final AtomicInteger errors =
            new AtomicInteger(0);

    private static void authenticate(
            BufferedReader input,
            PrintWriter output) throws IOException {

        output.println("AUTH " + PASSWORD);

        String response = input.readLine();

        if (!"OK".equals(response)) {
            throw new IOException("Authentication failed: " + response);
        }
    }

    public static void main(String[] args) throws Exception {

        System.out.println("Starting RPUSH / LPOP Stress Test...");

        // Prepare initial list with 1000 elements
        try (Socket socket = new Socket(HOST, PORT);
             BufferedReader input = new BufferedReader(
                     new InputStreamReader(socket.getInputStream()));
             PrintWriter output = new PrintWriter(
                     socket.getOutputStream(), true)) {

            authenticate(input, output);

            output.println("DEL " + KEY);
            System.out.println("DEL: " + input.readLine());

            StringBuilder command = new StringBuilder("RPUSH " + KEY);

            for (int i = 0; i < OPERATIONS; i++) {
                command.append(" initial").append(i);
            }

            output.println(command);

            String response = input.readLine();

            System.out.println("Initial RPUSH: " + response);

            if (!String.valueOf(OPERATIONS).equals(response)) {
                throw new IllegalStateException(
                        "Initial list setup failed: " + response);
            }
        }

        Thread producer = new Thread(() -> {

            try (Socket socket = new Socket(HOST, PORT);
                 BufferedReader input = new BufferedReader(
                         new InputStreamReader(socket.getInputStream()));
                 PrintWriter output = new PrintWriter(
                         socket.getOutputStream(), true)) {

                authenticate(input, output);

                ready.countDown();
                start.await();

                for (int i = 0; i < OPERATIONS; i++) {

                    output.println("RPUSH " + KEY + " new" + i);

                    String response = input.readLine();

                    if (response == null
                            || response.startsWith("Error")
                            || response.startsWith("WRONGTYPE")) {
                        errors.incrementAndGet();
                    }
                }

                System.out.println("Producer completed.");

            } catch (Exception e) {
                errors.incrementAndGet();
                System.out.println("Producer error: " + e.getMessage());
            } finally {
                ready.countDown();
            }
        });

        Thread consumer = new Thread(() -> {

            try (Socket socket = new Socket(HOST, PORT);
                 BufferedReader input = new BufferedReader(
                         new InputStreamReader(socket.getInputStream()));
                 PrintWriter output = new PrintWriter(
                         socket.getOutputStream(), true)) {

                authenticate(input, output);

                ready.countDown();
                start.await();

                for (int i = 0; i < OPERATIONS; i++) {

                    output.println("LPOP " + KEY);

                    String response = input.readLine();

                    if (response == null
                            || "(nil)".equals(response)
                            || response.startsWith("Error")
                            || response.startsWith("WRONGTYPE")) {
                        errors.incrementAndGet();
                    }
                }

                System.out.println("Consumer completed.");

            } catch (Exception e) {
                errors.incrementAndGet();
                System.out.println("Consumer error: " + e.getMessage());
            } finally {
                ready.countDown();
            }
        });

        long startTime = System.currentTimeMillis();

        producer.start();
        consumer.start();

        // Wait until both clients are ready
        ready.await();

        // Start both operations together
        start.countDown();

        producer.join();
        consumer.join();

        long endTime = System.currentTimeMillis();

        // Check final list length
        try (Socket socket = new Socket(HOST, PORT);
             BufferedReader input = new BufferedReader(
                     new InputStreamReader(socket.getInputStream()));
             PrintWriter output = new PrintWriter(
                     socket.getOutputStream(), true)) {

            authenticate(input, output);

            output.println("LLEN " + KEY);

            String response = input.readLine();

            int actual = Integer.parseInt(response);
            int expected = OPERATIONS;

            System.out.println("\n======= STRESS TEST RESULT =======");
            System.out.println("Initial elements: " + OPERATIONS);
            System.out.println("RPUSH operations: " + OPERATIONS);
            System.out.println("LPOP operations: " + OPERATIONS);
            System.out.println("Expected final length: " + expected);
            System.out.println("Actual final length: " + actual);
            System.out.println("Errors: " + errors.get());
            System.out.println("Time: " + (endTime - startTime) + " ms");

            if (actual == expected && errors.get() == 0) {
                System.out.println("RESULT: PASS");
            } else {
                System.out.println("RESULT: FAIL");
            }
        }
    }
}
