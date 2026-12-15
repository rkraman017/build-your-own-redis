
package rediss;

import java.io.OutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class RespWriter {

    private final OutputStream output;

    public RespWriter(OutputStream output) {
        this.output = output;
    }

    private void write(String data) throws IOException {
        output.write(data.getBytes(StandardCharsets.UTF_8));
        output.flush();
    }

    public void writeSimpleString(String value) throws IOException {
        write("+" + value + "\r\n");
    }

    public void writeError(String message) throws IOException {
        write("-ERR " + message + "\r\n");
    }

    public void writeInteger(long value) throws IOException {
        write(":" + value + "\r\n");
    }

    public void writeBulkString(String value) throws IOException {

        if (value == null) {
            write("$-1\r\n");
            return;
        }

        byte[] data = value.getBytes(StandardCharsets.UTF_8);

        output.write(("$" + data.length + "\r\n")
                .getBytes(StandardCharsets.UTF_8));

        output.write(data);
        output.write("\r\n".getBytes(StandardCharsets.UTF_8));
        output.flush();
    }

    public void writeNull() throws IOException {
        write("$-1\r\n");
    }
}
