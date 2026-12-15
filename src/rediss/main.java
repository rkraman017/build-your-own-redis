
package rediss;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Properties;
import java.util.logging.FileHandler;
import java.util.logging.Logger;
import java.util.logging.Level;
import java.util.logging.SimpleFormatter;

public class main {

    private static final Logger logger =
            Logger.getLogger(main.class.getName());

    public static void main(String[] args) throws Exception {

        // LOGGING CONFIGURATION
        FileHandler fileHandler =
                new FileHandler("redis-server.log", true);

        fileHandler.setFormatter(new SimpleFormatter());
        logger.addHandler(fileHandler);
        logger.setLevel(Level.ALL);

        Logger.getLogger("").addHandler(fileHandler);
        Logger.getLogger("").setLevel(Level.ALL);

        logger.info("Mini Redis Server Starting...");

        int port = 6380;

        Properties database = new Properties();

        // LOAD STRING DATABASE
        String dataDir = System.getenv().getOrDefault("REDIS_DATA_DIR", ".");
        File directory = new File(dataDir);
        directory.mkdirs();

        File file = new File(directory, "redis-data.properties");

        if (file.exists()) {
            try (FileInputStream fis =
                         new FileInputStream(file)) {

                database.load(fis);

            } catch (IOException e) {
                logger.log(Level.SEVERE,
                        "Error loading string database", e);
            }
        }

        // LOAD LIST DATABASE
        ClientHandler.loadListDatabase();

        // LOAD EXPIRY TIMES
        ClientHandler.loadExpiryTimes(database);

        // START SERVER
        ServerSocket server = new ServerSocket(port);

        System.out.println("Mini Redis Server Started!");
        System.out.println("Port: " + port);

        logger.info("Mini Redis Server Started on port " + port);

        // ACCEPT CLIENT CONNECTIONS
        while (true) {

            Socket client = server.accept();

            System.out.println("Client Connected!");

            logger.info("New client connected: " +
                    client.getRemoteSocketAddress());

            ClientHandler handler =
                    new ClientHandler(client, database);

            Thread thread = new Thread(handler);
            thread.start();
        }
    }

    // SAVE DATABASE
    public static void saveDatabase(Properties database) {

        synchronized (database) {

            String dataDir = System.getenv()
                    .getOrDefault("REDIS_DATA_DIR", ".");

            File directory = new File(dataDir);
            directory.mkdirs();

            File file = new File(directory, "redis-data.properties");

            try (FileOutputStream fos = new FileOutputStream(file)) {

                database.store(fos, "Mini Redis Database");

            } catch (Exception e) {

                logger.log(Level.SEVERE, "Error saving database", e);
            }
        }
    }
}
