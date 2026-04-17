package com.example.hellocli;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class CsvImportRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CsvImportRunner.class);
    private final CsvImportService csvImportService;

    public CsvImportRunner(CsvImportService csvImportService) {
        this.csvImportService = csvImportService;
    }

    @Override
    public void run(ApplicationArguments args) {
        String input = readInputPath(args);
        if (input == null || input.isBlank()) {
            log.info("Usage: mvn spring-boot:run -Dspring-boot.run.arguments=\"--input=ad_data.csv\"");
            return;
        }

        Path csvFile = Paths.get(input);
        csvImportService.importCsv(csvFile);
    }

    private String readInputPath(ApplicationArguments args) {
        List<String> options = args.getOptionValues("input");
        if (options != null && !options.isEmpty()) {
            return options.get(0);
        }
        if (!args.getNonOptionArgs().isEmpty()) {
            return args.getNonOptionArgs().get(0);
        }
        return null;
    }
}
