package rediss;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class RespTest {

    public static void main(String[] args) throws Exception {

        String resp =
                "*3\r\n$3\r\nSET\r\n$4\r\nname\r\n$7\r\nRaushan\r\n" +
                        "*2\r\n$3\r\nGET\r\n$4\r\nname\r\n" +
                        "*1\r\n$4\r\nPING\r\n";

        ByteArrayInputStream input =
                new ByteArrayInputStream(
                        resp.getBytes(StandardCharsets.UTF_8)
                );

        List<String> command;

        while ((command = RespProtocol.readCommand(input)) != null) {
            System.out.println(command);
        }
    }
}