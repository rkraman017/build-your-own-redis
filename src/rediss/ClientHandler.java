package rediss;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.Properties;
import java.util.concurrent.*;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.logging.Logger;
import java.util.logging.Level;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.io.SequenceInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;

public class ClientHandler implements Runnable {
    private static final ScheduledExecutorService scheduler =
            Executors.newScheduledThreadPool(1);
    private static final Map<String, List<String>> listDatabase =
            new ConcurrentHashMap<>();
    // AUTH CONFIGURATION for password.....
    private static final String REDIS_PASSWORD = "mypassword";
    private boolean authenticated = false;
    private static final Logger logger =
            Logger.getLogger(ClientHandler.class.getName());

    private static final ConcurrentHashMap<String, Long> expiryTimes =
            new ConcurrentHashMap<>();
    private Socket client;
    private Properties database;


    private static boolean hasListKey(String key) {
        return listDatabase.containsKey(key);
    }

    private static boolean hasStringKey(Properties database, String key) {
        return database.containsKey(key);
    }

    private static void removeExpiry(String key) {
        synchronized (expiryTimes) {
            if (expiryTimes.remove(key) != null) {
                saveExpiryTimes();
            }
        }
    }

    private static void scheduleExpiry(String key, long expireAt, Properties database) {

        long delay = Math.max(0L, expireAt - System.currentTimeMillis());

        scheduler.schedule(() -> {

            synchronized (database) {
                synchronized (listDatabase) {
                    synchronized (expiryTimes) {

                        Long currentExpiry = expiryTimes.get(key);

                        if (currentExpiry != null
                                && currentExpiry.longValue() == expireAt
                                && System.currentTimeMillis() >= expireAt) {

                            database.remove(key);
                            listDatabase.remove(key);
                            expiryTimes.remove(key);

                            main.saveDatabase(database);
                            saveListDatabase();
                            saveExpiryTimes();
                        }
                    }
                }
            }

        }, delay, TimeUnit.MILLISECONDS);
    }

    private static String wrongTypeMessage() {
        return "WRONGTYPE Operation against a key holding the wrong kind of value";
    }

    public ClientHandler(Socket client, Properties database) {
        this.client = client;
        this.database = database;
    }

    // RESP CLIENT HANDLER

    private void handleRespClient(InputStream input, OutputStream output)
            throws IOException {
        RespWriter writer = new RespWriter(output);
        List<String> command;
        while ((command = RespProtocol.readCommand(input)) != null) {
            if (command.isEmpty()) {
                writer.writeError("Empty command");
                continue;
            }
            String cmd = command.get(0).toUpperCase();
            // AUTH
            if (cmd.equals("AUTH")) {
                if (command.size() != 2 || command.get(1) == null) {
                    writer.writeError("AUTH password");
                } else if (REDIS_PASSWORD.equals(command.get(1))) {
                    authenticated = true;
                    writer.writeSimpleString("OK");
                } else {
                    writer.writeError("WRONGPASS Invalid password");
                }
                continue;
            }
            // Authentication check
            if (!authenticated) {
                writer.writeError("NOAUTH Authentication required");
                continue;
            }
            // PING
            if (cmd.equals("PING")) {

                if (command.size() == 1) {
                    writer.writeSimpleString("PONG");
                } else if (command.size() == 2 && command.get(1) != null) {
                    writer.writeBulkString(command.get(1));
                } else {
                    writer.writeError("Wrong number of arguments for PING");
                }
            }
            // SET
            else if (cmd.equals("SET")) {
                if (command.size() != 3
                        || command.get(1) == null
                        || command.get(2) == null) {
                    writer.writeError("SET key value");
                } else {
                    String key = command.get(1);
                    String value = command.get(2);
                    synchronized (database) {
                        synchronized (listDatabase) {
                            synchronized (expiryTimes) {

                                database.setProperty(key, value);
                                listDatabase.remove(key);
                                expiryTimes.remove(key);

                                main.saveDatabase(database);
                                saveListDatabase();
                                saveExpiryTimes();
                            }
                        }
                    }
                    writer.writeSimpleString("OK");
                }
            }

            // GET
            else if (cmd.equals("GET")) {
                if (command.size() != 2 || command.get(1) == null) {
                    writer.writeError("GET key");
                } else {
                    String key = command.get(1);
                    synchronized (database) {
                        synchronized (listDatabase) {
                            if (listDatabase.containsKey(key)) {
                                writer.writeError(
                                        "WRONGTYPE Operation against a key holding the wrong kind of value"
                                );
                            } else {

                                String value = database.getProperty(key);
                                writer.writeBulkString(value);
                            }
                        }
                    }
                }

            }



            // EXIT

            else if (cmd.equals("QUIT")) {
                writer.writeSimpleString("OK");
                break;
            }
            // Unknown command
            else {
                writer.writeError("Unknown command '" + cmd + "'");
            }
        }
    }

    ///  SAVE ExpiryTime....


    public static void saveExpiryTimes() {

        synchronized (expiryTimes) {

            Properties properties = new Properties();

            for (Map.Entry<String, Long> entry : expiryTimes.entrySet()) {

                properties.setProperty(
                        entry.getKey(),
                        String.valueOf(entry.getValue())
                );
            }

            String dataDir = System.getenv()
                    .getOrDefault("REDIS_DATA_DIR", ".");

            File directory = new File(dataDir);
            directory.mkdirs();

            File file = new File(directory, "redis-expiry.properties");

            try (FileOutputStream fos = new FileOutputStream(file)) {

                properties.store(fos, "Mini Redis Expiry Database");

            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }


    /// LOADEXPIRYTIME....


    public static void loadExpiryTimes(Properties database) {
        String dataDir = System.getenv().getOrDefault("REDIS_DATA_DIR", ".");
        File directory = new File(dataDir);
        File file = new File(directory, "redis-expiry.properties");

        Properties properties = new Properties();

        if (!file.exists()) {
            System.out.println("Expiry file not found. Starting fresh.");
            return;
        }

        try (FileInputStream fis = new FileInputStream(file)) {
            properties.load(fis);

            long currentTime = System.currentTimeMillis();

            for (String key : properties.stringPropertyNames()) {
                long expireAt = Long.parseLong(properties.getProperty(key));

                if (expireAt > currentTime) {
                    expiryTimes.put(key, expireAt);
                    scheduleExpiry(key, expireAt, database);
                } else {
                    synchronized (database) {
                        synchronized (listDatabase) {
                            synchronized (expiryTimes) {
                                database.remove(key);
                                listDatabase.remove(key);
                                expiryTimes.remove(key);
                                main.saveDatabase(database);
                                saveListDatabase();
                                saveExpiryTimes();
                            }
                        }
                    }
                }
            }
        } catch (IOException | NumberFormatException e) {
            logger.log(Level.SEVERE, "Could not load expiry data", e);
        }
    }


// SAVELIST DATABASE.....


    public static void saveListDatabase() {

        synchronized (listDatabase) {

            Properties properties = new Properties();

            for (Map.Entry<String, List<String>> entry
                    : listDatabase.entrySet()) {

                List<String> list = entry.getValue();
                StringBuilder data = new StringBuilder();

                for (String item : list) {

                    if (data.length() > 0) {
                        data.append(",");
                    }

                    String encoded = Base64.getEncoder()
                            .encodeToString(item.getBytes(
                                    java.nio.charset.StandardCharsets.UTF_8));

                    data.append(encoded);
                }

                properties.setProperty(entry.getKey(), data.toString());
            }

            String dataDir = System.getenv()
                    .getOrDefault("REDIS_DATA_DIR", ".");

            File directory = new File(dataDir);
            directory.mkdirs();

            File file = new File(directory, "redis-lists.properties");

            try (FileOutputStream fos = new FileOutputStream(file)) {

                properties.store(fos, "Mini Redis List Database");

            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    ///  LOADLIST DATABASE...


    public static void loadListDatabase() {

        String dataDir = System.getenv()
                .getOrDefault("REDIS_DATA_DIR", ".");

        File directory = new File(dataDir);
        File file = new File(directory, "redis-lists.properties");

        Properties properties = new Properties();

        if (!file.exists()) {
            System.out.println("List database file not found. Starting fresh.");
            return;
        }

        try (FileInputStream fis = new FileInputStream(file)) {

            properties.load(fis);

            synchronized (listDatabase) {

                listDatabase.clear();

                for (String key : properties.stringPropertyNames()) {

                    String data = properties.getProperty(key);
                    List<String> list = new ArrayList<>();

                    if (data != null && !data.isEmpty()) {

                        String[] items = data.split(",", -1);

                        for (String item : items) {

                            String decoded = new String(
                                    Base64.getDecoder().decode(item),
                                    java.nio.charset.StandardCharsets.UTF_8
                            );

                            list.add(decoded);
                        }
                    }
                    listDatabase.put(key, list);
                }
            }

        } catch (IOException | IllegalArgumentException e) {
            e.printStackTrace();
        }
    }


    @Override
    public void run () {
//...................................
        try (
                BufferedReader input = new BufferedReader(
                        new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                PrintWriter output = new PrintWriter(
                        new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8), true)
        ) {
            logger.info("Client connected");
            String message;
            while ((message = input.readLine()) != null) {

                logger.info("Command received: " +
                        message.split(" ")[0].toUpperCase());

                // AUTH COMMAND
                if (message.regionMatches(true, 0, "AUTH ", 0, 5)) {
                    String password = message.substring(5).trim();
                    if (password.isEmpty()) {
                        output.println("Error: AUTH password");
                    } else if (REDIS_PASSWORD.equals(password)) {
                        authenticated = true;
                        logger.info("Authentication successful");
                        output.println("OK");
                    } else {
                        logger.warning("Authentication failed");
                        output.println("WRONGPASS Invalid password");
                    }
                    continue;
                }
                // AUTHENTICATION CHECK.......
                if (!authenticated) {
                    output.println("NOAUTH Authentication required");
                    continue;
                }

                // PING Command brooo....
                if (message.equalsIgnoreCase("PING")) {
                    output.println("PONG");
                }

                // SET Command broo....
                else if (message.startsWith("SET ")) {
                    String[] parts = message.split("\\s+", 3);
                    if (parts.length == 3 && !parts[1].isEmpty()) {
                        String key = parts[1];
                        synchronized (database) {
                            synchronized (listDatabase) {
                                synchronized (expiryTimes) {
                                    database.setProperty(key, parts[2]);
                                    listDatabase.remove(key);
                                    expiryTimes.remove(key);
                                    main.saveDatabase(database);
                                    saveListDatabase();
                                    saveExpiryTimes();
                                }
                            }
                        }
                        output.println("OK");
                    } else {
                        output.println("Error: SET key value");
                    }
                }

                // GET Command broo....

                else if (message.startsWith("GET ")) {
                    String key = message.substring(4).trim();
                    synchronized (database) {
                        synchronized (listDatabase) {
                            if (listDatabase.containsKey(key)) {
                                output.println(wrongTypeMessage());
                            } else {
                                String value = database.getProperty(key);
                                output.println(value == null ? "(nil)" : value);
                            }
                        }
                    }
                }

                // STRLEN command block hai yee......

                else if (message.startsWith("STRLEN ")) {
                    String[] parts = message.split("\\s+", 2);
                    if (parts.length == 2) {
                        String key = parts[1].trim();
                        synchronized (database) {
                            synchronized (listDatabase) {

                                // Check WRONGTYPE
                                if (listDatabase.containsKey(key)) {

                                    output.println(wrongTypeMessage());

                                } else {

                                    String value = database.getProperty(key);

                                    if (value == null) {
                                        output.println(0);
                                    } else {
                                        output.println(value.length());
                                    }
                                }
                            }
                        }
                    } else {
                        output.println("Error: STRLEN key");
                    }
                }

                // APPEND COMMAND is se tumm na bhai add kr sakte hoo....

                else if (message.startsWith("APPEND ")) {
                    String[] parts = message.split("\\s+", 3);
                    if (parts.length == 3) {
                        String key = parts[1];
                        String appendValue = parts[2];
                        synchronized (database) {
                            synchronized (listDatabase) {
                                // Check WRONGTYPE
                                if (listDatabase.containsKey(key)) {
                                    output.println(wrongTypeMessage());

                                } else {
                                    String oldValue = database.getProperty(key);
                                    if (oldValue == null) {
                                        oldValue = "";
                                    }
                                    String newValue = oldValue + appendValue;
                                    database.setProperty(key, newValue);
                                    main.saveDatabase(database);
                                    output.println(newValue.length());
                                }
                            }
                        }

                    } else {

                        output.println("Error: APPEND key value");
                    }
                }

                // MSET command yaha hai....

                else if (message.startsWith("MSET ")) {
                    String[] parts = message.trim().split("\\s+");
                    if (parts.length >= 3 && parts.length % 2 == 1) {
                        synchronized (database) {
                            synchronized (listDatabase) {
                                synchronized (expiryTimes) {
                                    for (int i = 1; i < parts.length; i += 2) {
                                        String key = parts[i];
                                        String value = parts[i + 1];
                                        // Store string value
                                        database.setProperty(key, value);
                                        // Remove old list data if key was a list
                                        listDatabase.remove(key);
                                        // MSET removes existing expiry
                                        expiryTimes.remove(key);
                                    }
                                    // Save all databases
                                    main.saveDatabase(database);
                                    saveListDatabase();
                                    saveExpiryTimes();
                                }
                            }
                        }
                        output.println("OK");
                    } else {
                        output.println("Error: MSET key value [key value ...]");
                    }
                }

                //MGET COMMAND yaha hai....

                else if (message.startsWith("MGET ")) {
                    String[] parts = message.trim().split("\\s+");
                    if (parts.length >= 2) {
                        synchronized (database) {
                            synchronized (listDatabase) {
                                for (int i = 1; i < parts.length; i++) {
                                    String key = parts[i];
                                    // Check WRONGTYPE
                                    if (listDatabase.containsKey(key)) {
                                        output.println(wrongTypeMessage());
                                    } else {
                                        String value = database.getProperty(key);
                                        if (value == null) {
                                            output.println("(nil)");
                                        } else {
                                            output.println(value);
                                        }
                                    }
                                }
                                // End marker for Java client
                                output.println("END");
                            }
                        }
                    } else {
                        output.println("Error: MGET key [key ...]");
                    }
                }

                // SETNX COMMAND hai yaha.....

                else if (message.startsWith("SETNX ")) {
                    String[] parts = message.split("\\s+", 3);
                    if (parts.length == 3) {
                        synchronized (database) {
                            synchronized (listDatabase) {
                                if (database.containsKey(parts[1]) || listDatabase.containsKey(parts[1])) {
                                    output.println(0);
                                } else {
                                    database.setProperty(parts[1], parts[2]);
                                    main.saveDatabase(database);
                                    output.println(1);
                                }
                            }
                        }
                    } else {
                        output.println("Error: SETNX key value");
                    }
                }

                // GETSET COMMAND .....

                else if (message.startsWith("GETSET ")) {
                    String[] parts = message.split("\\s+", 3);
                    if (parts.length == 3) {
                        synchronized (database) {
                            synchronized (listDatabase) {
                                synchronized (expiryTimes) {
                                    String oldValue = database.getProperty(parts[1]);
                                    boolean wasList = listDatabase.containsKey(parts[1]);
                                    if (wasList) {
                                        output.println(wrongTypeMessage());
                                    } else {
                                        database.setProperty(parts[1], parts[2]);
                                        expiryTimes.remove(parts[1]);
                                        main.saveDatabase(database);
                                        saveExpiryTimes();
                                        output.println(oldValue == null ? "(nil)" : oldValue);
                                    }
                                }
                            }
                        }
                    } else {
                        output.println("Error: GETSET key value");
                    }
                }

                // TYPE Command yaha hai....

                else if (message.startsWith("TYPE ")) {
                    String[] parts = message.split("\\s+", 2);
                    if (parts.length == 2) {
                        String key = parts[1].trim();
                        synchronized (database) {
                            synchronized (listDatabase) {
                                if (database.containsKey(key)) {
                                    output.println("string");
                                } else if (listDatabase.containsKey(key)) {
                                    output.println("list");
                                } else {
                                    output.println("none");
                                }
                            }
                        }
                    } else {
                        output.println("Error: TYPE key");
                    }
                }

                // RENAME Command yaha hai.....

                else if (message.startsWith("RENAME ")) {
                    String[] parts = message.split("\\s+", 3);
                    if (parts.length == 3) {
                        String oldKey = parts[1];
                        String newKey = parts[2];
                        synchronized (database) {
                            synchronized (listDatabase) {
                                synchronized (expiryTimes) {
                                    boolean stringExists = database.containsKey(oldKey);
                                    boolean listExists = listDatabase.containsKey(oldKey);
                                    if (!stringExists && !listExists) {
                                        output.println("ERR no such key");
                                    } else if (oldKey.equals(newKey)) {
                                        output.println("OK");
                                    } else {
                                        database.remove(newKey);
                                        listDatabase.remove(newKey);
                                        if (stringExists) {
                                            String value = database.getProperty(oldKey);
                                            database.setProperty(newKey, value);
                                            database.remove(oldKey);
                                        } else {
                                            List<String> value = listDatabase.remove(oldKey);
                                            listDatabase.put(newKey, value);
                                        }
                                        Long ttl = expiryTimes.remove(oldKey);
                                        expiryTimes.remove(newKey);
                                        if (ttl != null) {
                                            expiryTimes.put(newKey, ttl);
                                            scheduleExpiry(newKey, ttl, database);
                                        }
                                        main.saveDatabase(database);
                                        saveListDatabase();
                                        saveExpiryTimes();
                                        output.println("OK");
                                    }
                                }
                            }
                        }
                    } else {
                        output.println("Error: RENAME oldkey newkey");
                    }
                }

                // EXPIRE sets a relative timeout in seconds.


                else if (message.startsWith("EXPIRE ")) {
                    String[] parts = message.split("\\s+", 3);
                    if (parts.length == 3) {
                        String key = parts[1];
                        try {
                            long seconds = Long.parseLong(parts[2]);
                            if (seconds <= 0) {
                                synchronized (database) {
                                    synchronized (listDatabase) {
                                        boolean existed = database.containsKey(key) || listDatabase.containsKey(key);
                                        if (existed) {
                                            database.remove(key);
                                            listDatabase.remove(key);
                                            synchronized (expiryTimes) {
                                                expiryTimes.remove(key);
                                                main.saveDatabase(database);
                                                saveListDatabase();
                                                saveExpiryTimes();
                                            }
                                        }
                                        output.println(existed ? 1 : 0);
                                    }
                                }
                            } else {
                                long expireAt = Math.addExact(
                                        System.currentTimeMillis(),
                                        Math.multiplyExact(seconds, 1000L)
                                );
                                synchronized (database) {
                                    synchronized (listDatabase) {
                                        if (!database.containsKey(key) && !listDatabase.containsKey(key)) {
                                            output.println(0);
                                        } else {
                                            synchronized (expiryTimes) {
                                                expiryTimes.put(key, expireAt);
                                                saveExpiryTimes();
                                            }
                                            scheduleExpiry(key, expireAt, database);
                                            output.println(1);
                                        }
                                    }
                                }
                            }
                        } catch (NumberFormatException e) {
                            output.println("Error: Invalid seconds");
                        } catch (ArithmeticException e) {
                            output.println("Error: Expiry time overflow");
                        }
                    } else {
                        output.println("Error: EXPIRE key seconds");
                    }
                }

                // EXPIREAT Command......

                else if (message.startsWith("EXPIREAT ")) {
                    String[] parts = message.split("\\s+", 3);
                    if (parts.length == 3) {
                        String key = parts[1];
                        try {
                            long timestamp = Long.parseLong(parts[2]);
                            long expireAt = Math.multiplyExact(timestamp, 1000L);

                            synchronized (database) {
                                synchronized (listDatabase) {
                                    if (!database.containsKey(key)
                                            && !listDatabase.containsKey(key)) {

                                        output.println(0);
                                    } else {
                                        synchronized (expiryTimes) {
                                            if (expireAt <= System.currentTimeMillis()) {
                                                database.remove(key);
                                                listDatabase.remove(key);
                                                expiryTimes.remove(key);

                                                main.saveDatabase(database);
                                                saveListDatabase();
                                                saveExpiryTimes();
                                                output.println(1);
                                            } else {
                                                expiryTimes.put(key, expireAt);
                                                saveExpiryTimes();
                                                // Schedule automatic key expiration
                                                scheduleExpiry(key, expireAt, database);
                                                output.println(1);
                                            }
                                        }
                                    }
                                }
                            }
                        } catch (NumberFormatException e) {
                            output.println("Error: Invalid timestamp");
                        } catch (ArithmeticException e) {
                            output.println("Error: Timestamp overflow");
                        }
                    } else {
                        output.println("Error: EXPIREAT key timestamp");
                    }
                }

                // TTL Command
                else if (message.startsWith("TTL ")) {
                    String[] parts = message.split("\\s+", 2);
                    if (parts.length == 2) {
                        String key = parts[1].trim();
                        synchronized (database) {
                            synchronized (listDatabase) {
                                boolean exists = database.containsKey(key) || listDatabase.containsKey(key);
                                if (!exists) {
                                    output.println(-2);
                                } else {
                                    synchronized (expiryTimes) {
                                        Long expireAt = expiryTimes.get(key);
                                        if (expireAt == null) {
                                            output.println(-1);
                                        } else {
                                            long remainingMillis = expireAt - System.currentTimeMillis();
                                            if (remainingMillis <= 0) {
                                                database.remove(key);
                                                listDatabase.remove(key);
                                                expiryTimes.remove(key);
                                                main.saveDatabase(database);
                                                saveListDatabase();
                                                saveExpiryTimes();
                                                output.println(-2);
                                            } else {
                                                output.println(remainingMillis / 1000);
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        output.println("Error: TTL key");
                    }
                }

                // PTTL command......

                else if (message.startsWith("PTTL ")) {
                    String[] parts = message.split("\\s+", 2);
                    if (parts.length == 2) {
                        String key = parts[1].trim();
                        synchronized (database) {
                            synchronized (listDatabase) {
                                boolean exists = database.containsKey(key) || listDatabase.containsKey(key);
                                if (!exists) {
                                    output.println(-2);
                                } else {
                                    synchronized (expiryTimes) {
                                        Long expireAt = expiryTimes.get(key);
                                        if (expireAt == null) {
                                            output.println(-1);
                                        } else {
                                            long remainingMillis = expireAt - System.currentTimeMillis();
                                            if (remainingMillis <= 0) {
                                                database.remove(key);
                                                listDatabase.remove(key);
                                                expiryTimes.remove(key);
                                                main.saveDatabase(database);
                                                saveListDatabase();
                                                saveExpiryTimes();
                                                output.println(-2);
                                            } else {
                                                output.println(remainingMillis);
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        output.println("Error: PTTL key");
                    }
                }

                // PERSIST Command........

                else if (message.startsWith("PERSIST ")) {
                    String[] parts = message.split("\\s+", 2);
                    if (parts.length == 2) {
                        String key = parts[1].trim();
                        synchronized (database) {
                            synchronized (listDatabase) {
                                if (!database.containsKey(key) && !listDatabase.containsKey(key)) {
                                    output.println(0);
                                } else {
                                    synchronized (expiryTimes) {
                                        Long removedExpiry = expiryTimes.remove(key);
                                        if (removedExpiry != null) {
                                            saveExpiryTimes();
                                            output.println(1);
                                        } else {
                                            output.println(0);
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        output.println("Error: PERSIST key");
                    }
                }

                // INCR COMMAND

                else if (message.startsWith("INCR ")) {
                    String key = message.substring(5).trim();
                    if (key.isEmpty()) {
                        output.println("Error: INCR key");
                    } else {
                        synchronized (database) {
                            synchronized (listDatabase) {
                                // WRONGTYPE check
                                if (listDatabase.containsKey(key)) {
                                    output.println(wrongTypeMessage());
                                } else {
                                    String value = database.getProperty(key);
                                    try {
                                        long number = (value == null)
                                                ? 1L
                                                : Math.addExact(Long.parseLong(value), 1L);
                                        database.setProperty(key, String.valueOf(number));
                                        main.saveDatabase(database);
                                        output.println(number);
                                    } catch (NumberFormatException e) {
                                        output.println("Error: Value is not integer");
                                    } catch (ArithmeticException e) {
                                        output.println("Error: Integer overflow");
                                    }
                                }
                            }
                        }
                    }
                }


                // INCRBY Command.....

                else if (message.startsWith("INCRBY ")) {
                    String[] parts = message.trim().split("\\s+", 3);
                    if (parts.length == 3) {
                        String key = parts[1];
                        try {
                            long increment = Long.parseLong(parts[2]);
                            synchronized (database) {
                                synchronized (listDatabase) {
                                    // WRONGTYPE check
                                    if (listDatabase.containsKey(key)) {
                                        output.println(wrongTypeMessage());
                                    } else {
                                        String oldValue = database.getProperty(key);
                                        long currentValue = 0L;
                                        if (oldValue != null) {
                                            currentValue = Long.parseLong(oldValue);
                                        }
                                        long newValue = Math.addExact(currentValue, increment);
                                        database.setProperty(key, String.valueOf(newValue));
                                        main.saveDatabase(database);
                                        output.println(newValue);
                                    }
                                }
                            }
                        } catch (NumberFormatException e) {
                            output.println("Error: Value is not a valid integer");
                        } catch (ArithmeticException e) {
                            output.println("Error: Integer overflow");
                        }
                    } else {
                        output.println("Error: INCRBY key increment");
                    }
                }

                //DECRBY command.....

                else if (message.startsWith("DECRBY ")) {
                    String[] parts = message.trim().split("\\s+", 3);
                    if (parts.length == 3) {
                        String key = parts[1];
                        try {
                            long decrement = Long.parseLong(parts[2]);
                            synchronized (database) {
                                synchronized (listDatabase) {
                                    // WRONGTYPE check
                                    if (listDatabase.containsKey(key)) {
                                        output.println(wrongTypeMessage());
                                    } else {
                                        String oldValue = database.getProperty(key);
                                        long currentValue = 0L;
                                        if (oldValue != null) {
                                            currentValue = Long.parseLong(oldValue);
                                        }
                                        long newValue = Math.subtractExact(currentValue, decrement);
                                        database.setProperty(key, String.valueOf(newValue));
                                        main.saveDatabase(database);
                                        output.println(newValue);
                                    }
                                }
                            }
                        } catch (NumberFormatException e) {
                            output.println("Error: Value is not a valid integer");
                        } catch (ArithmeticException e) {
                            output.println("Error: Integer overflow");
                        }
                    } else {
                        output.println("Error: DECRBY key decrement");
                    }
                }


                //LPUSH COmmand......

                else if (message.startsWith("LPUSH ")) {
                    String[] parts = message.trim().split("\\s+");
                    if (parts.length >= 3) {
                        String key = parts[1];
                        synchronized (database) {
                            synchronized (listDatabase) {
                                if (database.containsKey(key)) {
                                    output.println(wrongTypeMessage());
                                } else {
                                    List<String> list = listDatabase.computeIfAbsent(key, k -> new ArrayList<>());
                                    for (int i = 2; i < parts.length; i++) {
                                        list.add(0, parts[i]);
                                    }
                                    saveListDatabase();
                                    output.println(list.size());
                                }
                            }
                        }
                    } else {
                        output.println("Error: LPUSH key value [value ...]");
                    }
                }

                // RPUSH COMMAND

                else if (message.startsWith("RPUSH ")) {
                    String[] parts = message.trim().split("\\s+");
                    if (parts.length >= 3) {
                        String key = parts[1];
                        synchronized (database) {
                            synchronized (listDatabase) {
                                // WRONGTYPE check
                                if (database.containsKey(key)) {
                                    output.println(wrongTypeMessage());
                                } else {
                                    List<String> list = listDatabase.computeIfAbsent(
                                            key, k -> new ArrayList<>()
                                    );
                                    // Add all values to the list
                                    for (int i = 2; i < parts.length; i++) {
                                        list.add(parts[i]);
                                    }
                                    saveListDatabase();
                                    output.println(list.size());
                                }
                            }
                        }
                    } else {
                        output.println("Error: RPUSH key value [value ...]");
                    }
                }

                //LRANGE command.....

                else if (message.startsWith("LRANGE ")) {
                    String[] parts = message.trim().split("\\s+");
                    if (parts.length == 4) {
                        String key = parts[1];
                        try {
                            int start = Integer.parseInt(parts[2]);
                            int stop = Integer.parseInt(parts[3]);
                            synchronized (database) {
                                synchronized (listDatabase) {
                                    // WRONGTYPE check
                                    if (database.containsKey(key)) {
                                        output.println(wrongTypeMessage());
                                    } else {
                                        List<String> list = listDatabase.get(key);
                                        if (list != null) {
                                            int size = list.size();
                                            if (start < 0) {
                                                start = size + start;
                                            }
                                            if (stop < 0) {
                                                stop = size + stop;
                                            }
                                            start = Math.max(0, start);
                                            stop = Math.min(size - 1, stop);
                                            for (int i = start; i <= stop; i++) {
                                                if (i >= size) {
                                                    break;
                                                }
                                                output.println(list.get(i));
                                            }
                                        }
                                    }
                                    output.println("END");
                                }
                            }
                        } catch (NumberFormatException e) {
                            output.println("Error: Invalid index");
                        }
                    } else {
                        output.println("Error: LRANGE key start stop");
                    }
                }

                //LPOP Command.....

                else if (message.startsWith("LPOP ")) {
                    String[] parts = message.trim().split("\\s+");
                    if (parts.length == 2) {
                        String key = parts[1];
                        synchronized (database) {
                            synchronized (listDatabase) {
                                // WRONGTYPE check
                                if (database.containsKey(key)) {
                                    output.println(wrongTypeMessage());
                                } else {
                                    List<String> list = listDatabase.get(key);
                                    if (list == null || list.isEmpty()) {
                                        output.println("(nil)");
                                    } else {
                                        String removedValue = list.remove(0);
                                        if (list.isEmpty()) {
                                            listDatabase.remove(key);

                                            synchronized (expiryTimes) {
                                                expiryTimes.remove(key);
                                                saveExpiryTimes();
                                            }
                                        }
                                        saveListDatabase();
                                        output.println(removedValue);
                                    }
                                }
                            }
                        }
                    } else {
                        output.println("Error: LPOP key");
                    }
                }

                //RPOP Command.....

                else if (message.startsWith("RPOP ")) {
                    String[] parts = message.trim().split("\\s+");
                    if (parts.length == 2) {
                        String key = parts[1];
                        synchronized (database) {
                            synchronized (listDatabase) {
                                // WRONGTYPE check
                                if (database.containsKey(key)) {
                                    output.println(wrongTypeMessage());
                                } else {
                                    List<String> list = listDatabase.get(key);
                                    if (list == null || list.isEmpty()) {
                                        output.println("(nil)");
                                    } else {
                                        String removedValue = list.remove(list.size() - 1);
                                        if (list.isEmpty()) {
                                            listDatabase.remove(key);

                                            synchronized (expiryTimes) {
                                                expiryTimes.remove(key);
                                                saveExpiryTimes();
                                            }
                                        }
                                        saveListDatabase();
                                        output.println(removedValue);
                                    }
                                }
                            }
                        }
                    } else {
                        output.println("Error: RPOP key");
                    }
                }

                //LLEN Command.....

                else if (message.startsWith("LLEN ")) {
                    String[] parts = message.trim().split("\\s+");
                    if (parts.length == 2) {
                        String key = parts[1];
                        synchronized (database) {
                            synchronized (listDatabase) {
                                // WRONGTYPE check
                                if (database.containsKey(key)) {

                                    output.println(wrongTypeMessage());

                                } else {
                                    List<String> list = listDatabase.get(key);
                                    if (list == null) {
                                        output.println(0);
                                    } else {
                                        output.println(list.size());
                                    }
                                }
                            }
                        }
                    } else {
                        output.println("Error: LLEN key");
                    }
                }

                // DECR COMMAND


                else if (message.startsWith("DECR ")) {
                    String key = message.substring(5).trim();
                    if (key.isEmpty()) {
                        output.println("Error: DECR key");
                    } else {
                        synchronized (database) {
                            synchronized (listDatabase) {
                                // WRONGTYPE check
                                if (listDatabase.containsKey(key)) {
                                    output.println(wrongTypeMessage());
                                } else {
                                    String value = database.getProperty(key);
                                    try {
                                        long number = (value == null)
                                                ? -1L
                                                : Math.subtractExact(Long.parseLong(value), 1L);
                                        database.setProperty(key, String.valueOf(number));
                                        main.saveDatabase(database);
                                        output.println(number);
                                    } catch (NumberFormatException e) {
                                        output.println("Error: Value is not integer");
                                    } catch (ArithmeticException e) {
                                        output.println("Error: Integer overflow");
                                    }
                                }
                            }
                        }
                    }
                }

                // EXISTS Command yaha hai....

                else if ((message.equalsIgnoreCase("EXISTS")) || message.startsWith("EXISTS ")) {

                    String[] parts = message.trim().split("\\s+");

                    if (parts.length < 2) {

                        output.println("Error: EXISTS key [key ...]");

                    } else {

                        int count = 0;

                        synchronized (database) {
                            synchronized (listDatabase) {
                                synchronized (expiryTimes) {

                                    for (int i = 1; i < parts.length; i++) {

                                        String key = parts[i];

                                        if (database.containsKey(key)
                                                || listDatabase.containsKey(key)) {

                                            count++;
                                        }
                                    }
                                }
                            }
                        }

                        output.println(count);
                    }
                }

                // DEL COMMAND

                else if (message.startsWith("DEL ")) {

                    String[] parts = message.trim().split("\\s+");

                    if (parts.length >= 2) {

                        int deletedCount = 0;

                        synchronized (database) {
                            synchronized (listDatabase) {
                                synchronized (expiryTimes) {

                                    for (int i = 1; i < parts.length; i++) {

                                        String key = parts[i];

                                        boolean deleted = false;

                                        // Delete String key
                                        if (database.remove(key) != null) {
                                            deleted = true;
                                        }

                                        // Delete List key
                                        if (listDatabase.remove(key) != null) {
                                            deleted = true;
                                        }

                                        // Delete expiry information
                                        Long removedExpiry = expiryTimes.remove(key);

                                        if (removedExpiry != null) {
                                            deleted = true;
                                        }

                                        if (deleted) {
                                            deletedCount++;
                                        }
                                    }

                                    // Save all databases once
                                    main.saveDatabase(database);
                                    saveListDatabase();
                                    saveExpiryTimes();
                                }
                            }
                        }

                        output.println(deletedCount);

                    } else {

                        output.println("Error: DEL key [key ...]");
                    }
                }

                //FLUSHALL COmmand add yaha hai bro....

                else if (message.equalsIgnoreCase("FLUSHALL")) {

                    synchronized (database) {
                        synchronized (listDatabase) {
                            synchronized (expiryTimes) {

                                // Clear String database
                                database.clear();

                                // Clear List database
                                listDatabase.clear();

                                // Clear Expiry database
                                expiryTimes.clear();

                                // Save all databases
                                main.saveDatabase(database);
                                saveListDatabase();
                                saveExpiryTimes();
                            }
                        }
                    }

                    output.println("OK");
                }

                // KEYS Command bhi yaha hai.....


                else if (message.equalsIgnoreCase("KEYS")) {

                    synchronized (database) {
                        synchronized (listDatabase) {
                            synchronized (expiryTimes) {

                                LinkedHashSet<String> keys = new LinkedHashSet<>();

                                // Collect String keys
                                keys.addAll(database.stringPropertyNames());

                                // Collect List keys
                                keys.addAll(listDatabase.keySet());

                                long currentTime = System.currentTimeMillis();

                                boolean expiryChanged = false;

                                // Remove expired keys
                                java.util.Iterator<String> iterator = keys.iterator();

                                while (iterator.hasNext()) {

                                    String key = iterator.next();

                                    Long expireAt = expiryTimes.get(key);

                                    if (expireAt != null && currentTime >= expireAt) {

                                        database.remove(key);
                                        listDatabase.remove(key);
                                        expiryTimes.remove(key);

                                        iterator.remove();

                                        expiryChanged = true;
                                    }
                                }

                                // Save only if expired keys were removed
                                if (expiryChanged) {

                                    main.saveDatabase(database);
                                    saveListDatabase();
                                    saveExpiryTimes();
                                }

                                // Display remaining keys
                                for (String key : keys) {
                                    output.println(key);
                                }
                            }
                        }
                    }

                    output.println("END");
                }

                // EXIT Command yaha hai.....
                else if (message.equalsIgnoreCase("EXIT")) {
                    output.println("BYE");
                    break;
                }

                // Unknown Command yaha hai bahi......
                else {
                    logger.warning("Unknown command received: " + message);
                    output.println("Unknown Command");
                }
            }
        } catch (Exception e) {
            logger.log(Level.SEVERE, "Client connection error", e);
        } finally {
            try {
                logger.info("Client disconnected");
                client.close();
            } catch (Exception e) {
                logger.log(Level.SEVERE, "Error closing client connection", e);
            }
        }

    }
}
