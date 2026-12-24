import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.AsynchronousFileChannel;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import static java.nio.file.StandardOpenOption.*;

public class Main {
    static void copySync(Path source, Path target) throws IOException {
        try (FileChannel input = FileChannel.open(source, READ);
             FileChannel output = FileChannel.open(target, CREATE, WRITE, TRUNCATE_EXISTING)) {
            ByteBuffer buffer = ByteBuffer.allocate(8192);

            while (input.read(buffer) != -1) {
                // Переключаем буфер с заполнения на чтение
                buffer.flip();
                while (buffer.hasRemaining()) {
                    output.write(buffer);
                }
                buffer.clear();
            }
        }
    }

    static class AsyncCopy {
        final AsynchronousFileChannel input;
        final AsynchronousFileChannel output;
        final ByteBuffer buffer = ByteBuffer.allocate(8192);
        long position;
        Future<Integer> operation;
        boolean writing;

        AsyncCopy(AsynchronousFileChannel input, AsynchronousFileChannel output) {
            this.input = input;
            this.output = output;
            operation = input.read(buffer, 0);
        }

        void nextStep() throws InterruptedException, ExecutionException {
            if (operation == null) return;
            int count = operation.get();
            if (count == -1) {
                operation = null;
                return;
            }

            if (writing) {
                position += count;
            } else {
                buffer.flip();
            }

            writing = buffer.hasRemaining();
            if (writing) {
                operation = output.write(buffer, position);
            } else {
                buffer.clear();
                operation = input.read(buffer, position);
            }
        }
    }

    static void copyAsync(Path file1, Path file2)
            throws IOException, InterruptedException, ExecutionException {
        try (var in1 = AsynchronousFileChannel.open(file1, READ);
             var in2 = AsynchronousFileChannel.open(file2, READ);
             var out1 = AsynchronousFileChannel.open(Path.of("async1.txt"), CREATE, WRITE, TRUNCATE_EXISTING);
             var out2 = AsynchronousFileChannel.open(Path.of("async2.txt"), CREATE, WRITE, TRUNCATE_EXISTING)) {

            // Запускаем чтение обоих файлов до ожидания первого результата
            AsyncCopy first = new AsyncCopy(in1, out1);
            AsyncCopy second = new AsyncCopy(in2, out2);

            while (first.operation != null || second.operation != null) {
                first.nextStep();
                second.nextStep();
            }
        }
    }

    public static void main(String[] args) {
        Path file1 = Path.of("file1.txt");
        Path file2 = Path.of("file2.txt");

        try {
            long start = System.currentTimeMillis();
            copySync(file1, Path.of("copy1.txt"));
            copySync(file2, Path.of("copy2.txt"));
            long time = System.currentTimeMillis() - start;
            System.out.println("Синхронное копирование: " + time + " мс");

            start = System.currentTimeMillis();
            copyAsync(file1, file2);
            time = System.currentTimeMillis() - start;
            System.out.println("Асинхронное копирование: " + time + " мс");
        } catch (IOException | ExecutionException e) {
            System.out.println("Ошибка копирования: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println("Копирование прервано");
        }
    }
}
