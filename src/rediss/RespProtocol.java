
package rediss;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class RespProtocol {

    // Read one RESP command (Array of Bulk Strings)
    public static List<String> readCommand(InputStream input)
            throws IOException {

        String header = readLine(input);

        if (header == null) {
            return null;
        }

        if (!header.startsWith("*")) {
            throw new IOException("Invalid RESP array header");
        }

        int count;

        try {
            count = Integer.parseInt(header.substring(1));
        } catch (NumberFormatException e) {
            throw new IOException("Invalid RESP array length");
        }

        if (count < 0) {
            throw new IOException("Invalid RESP array length");
        }

        List<String> command = new ArrayList<>();

        for (int i = 0; i < count; i++) {

            String bulkHeader = readLine(input);

            if (bulkHeader == null || !bulkHeader.startsWith("$")) {
                throw new IOException("Invalid RESP bulk string");
            }

            int length;

            try {
                length = Integer.parseInt(bulkHeader.substring(1));
            } catch (NumberFormatException e) {
                throw new IOException("Invalid bulk string length");
            }

            if (length == -1) {
                command.add(null);
                continue;
            }

            if (length < -1) {
                throw new IOException("Invalid bulk string length");
            }

            byte[] data = readExact(input, length);

            consumeCRLF(input);

            command.add(
                    new String(data, StandardCharsets.UTF_8)
            );
        }

        return command;
    }

    private static String readLine(InputStream input)
            throws IOException {

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        int previous = -1;

        while (true) {
            int current = input.read();

            if (current == -1) {
                if (buffer.size() == 0 && previous == -1) {
                    return null;
                }
                throw new EOFException("Unexpected end of RESP line");
            }

            if (previous == '\r' && current == '\n') {
                byte[] bytes = buffer.toByteArray();
                return new String(
                        bytes, 0, bytes.length - 1,
                        StandardCharsets.UTF_8
                );
            }

            buffer.write(current);
            previous = current;
        }
    }

    private static byte[] readExact(InputStream input, int length)
            throws IOException {

        byte[] data = new byte[length];
        int offset = 0;

        while (offset < length) {
            int read = input.read(data, offset, length - offset);

            if (read == -1) {
                throw new EOFException("Incomplete RESP bulk string");
            }

            offset += read;
        }

        return data;
    }

    private static void consumeCRLF(InputStream input)
            throws IOException {

        int cr = input.read();
        int lf = input.read();

        if (cr != '\r' || lf != '\n') {
            throw new IOException("Missing RESP CRLF");
        }
    }
}

