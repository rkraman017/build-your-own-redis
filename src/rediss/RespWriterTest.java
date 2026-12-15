
package rediss;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

public class RespWriterTest {

    public static void main(String[] args) throws Exception {

        ByteArrayOutputStream output =
                new ByteArrayOutputStream();

        RespWriter writer = new RespWriter(output);

        writer.writeSimpleString("OK");
        writer.writeError("Invalid command");
        writer.writeInteger(100);
        writer.writeBulkString("Raushan");
        writer.writeNull();

        System.out.println(
                output.toString(StandardCharsets.UTF_8)
                        .replace("\r", "\\r")
                        .replace("\n", "\\n\n")
        );
    }
}
