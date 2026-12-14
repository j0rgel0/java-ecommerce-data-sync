package dev.orderflow;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

@Service
class ImportService {
    static final int MAX_ROWS = 1000;
    static final int MAX_BYTES = 1024 * 1024;

    private final JobLauncher launcher;
    private final Job job;
    private final Ledger ledger;

    ImportService(JobLauncher launcher, Job job, Ledger ledger) {
        this.launcher = launcher;
        this.job = job;
        this.ledger = ledger;
    }

    Ledger.Receipt run(String seller, byte[] bytes, int pages, int retries) throws Exception {
        if (bytes.length > MAX_BYTES) throw new ResponseStatusException(PAYLOAD_TOO_LARGE, "Maximum 1 MiB");
        String csv;
        try {
            csv = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException error) {
            throw new ResponseStatusException(BAD_REQUEST, "Expected UTF-8");
        }
        if (csv.startsWith("\uFEFF")) csv = csv.substring(1);
        var lines = csv.lines().limit(MAX_ROWS + 2).toList();
        if (lines.size() < 2 || !CsvRow.HEADER.equals(lines.get(0))) {
            throw new ResponseStatusException(BAD_REQUEST, "Expected the sales header and at least one row");
        }
        if (lines.size() > MAX_ROWS + 1) throw new ResponseStatusException(PAYLOAD_TOO_LARGE, "Maximum 1000 rows");
        String id = UUID.randomUUID().toString();
        var path = Files.createTempFile("orderflow-", ".csv");
        try {
            Files.writeString(path, csv);
            var parameters = new JobParametersBuilder().addString("run", id)
                .addString("seller", seller).addString("path", path.toString(), false)
                .addLong("pages", (long) pages).addLong("retries", (long) retries).toJobParameters();
            var execution = launcher.run(job, parameters);
            if (execution.getStatus() != BatchStatus.COMPLETED) {
                throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Import failed. Replaying the CSV is safe.");
            }
            return ledger.receipt(seller, id);
        } finally {
            Files.deleteIfExists(path);
        }
    }
}
