
package rediss;

import java.io.*;
import java.net.Socket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public class FlushAllStressTest {

    static final String HOST = "localhost";
    static final int PORT = 6380;
    static final String PASSWORD = "mypassword";

    static AtomicInteger errors = new AtomicInteger(0);
    static CountDownLatch start = new CountDownLatch(1);

    static class Worker implements Runnable {
        private final int id;

        Worker(int id) {
            this.id = id;
        }

        @Override
        public void run() {
            try (Socket socket = new Socket(HOST, PORT);
                 BufferedReader input = new BufferedReader(
                         new InputStreamReader(socket.getInputStream()));
                 PrintWriter output = new PrintWriter(
                         socket.getOutputStream(), true)) {

                output.println("AUTH " + PASSWORD);
                input.readLine();

                start.await();

                for (int i = 0; i < 100; i++) {
                    output.println("SET worker" + id + "_" + i + " value");
                    String response = input.readLine();

                    if (response == null) {
                        errors.incrementAndGet();
                        break;
                    }
                }

            } catch (Exception e) {
                errors.incrementAndGet();
                e.printStackTrace();
            }
        }
    }

    static class FlushWorker implements Runnable {
        @Override
        public void run() {
            try (Socket socket = new Socket(HOST, PORT);
                 BufferedReader input = new BufferedReader(
                         new InputStreamReader(socket.getInputStream()));
                 PrintWriter output = new PrintWriter(
                         socket.getOutputStream(), true)) {

                output.println("AUTH " + PASSWORD);
                input.readLine();

                start.await();

                for (int i = 0; i < 20; i++) {
                    output.println("FLUSHALL");
                    String response = input.readLine();

                    if (response == null) {
                        errors.incrementAndGet();
                        break;
                    }
                }

            } catch (Exception e) {
                errors.incrementAndGet();
                e.printStackTrace();
            }
        }
    }

    public static void main(String[] args)
            throws InterruptedException {

        Thread[] workers = new Thread[4];

        for (int i = 0; i < 3; i++) {
            workers[i] = new Thread(new Worker(i));
        }

        workers[3] = new Thread(new FlushWorker());

        for (Thread worker : workers) {
            worker.start();
        }

        System.out.println("Starting FLUSHALL concurrency test...");
        start.countDown();

        for (Thread worker : workers) {
            worker.join();
        }

        System.out.println("Test completed.");
        System.out.println("Errors: " + errors.get());
    }
}
