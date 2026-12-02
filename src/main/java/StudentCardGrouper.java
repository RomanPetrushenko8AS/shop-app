import com.opencsv.CSVParserBuilder;
import com.opencsv.CSVReader;
import com.opencsv.CSVReaderBuilder;
import com.opencsv.CSVWriter;
import com.opencsv.bean.CsvToBean;
import com.opencsv.bean.CsvToBeanBuilder;
import com.opencsv.exceptions.CsvException;
import java.io.BufferedWriter;
import java.util.TreeMap;
import java.util.Collection;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class StudentCardGrouper {

    /**
     * Одна проблема, найденная при чтении: чья запись, какое поле, что не так.
     */
    public record Problem(String uid, String field, String message) {
    }

    private static final List<String> REQUIRED_COLUMNS = List.of(
            "UID студенческого билета", "СНИЛС", "Номер студ. билета",
            "Дата выдачи студ. билета", "Реквизиты ДУЛа", "ИД ИС ВУЗа");

    private final Map<String, Long> group1 = new HashMap<>(); // UID -> ИД ИС ВУЗа
    private final Map<String, String> group2 = new HashMap<>(); // UID -> СНИЛС
    private final Map<String, String> group3 = new HashMap<>(); // UID -> ДУЛ (JSON)
    private final Map<String, String> group4 = new HashMap<>(); // UID -> номер + дата
    private final List<Problem> problems = new ArrayList<>();

    private int readRecords;     // сколько записей прочитал opencsv
    private int skippedRecords;  // сколько из них мы отбросили в classify()

    public void process(Path csvPath) throws IOException, CsvException {
        process(csvPath, StandardCharsets.UTF_8);
    }

    private void process(Path csvPath, Charset charset) throws IOException, CsvException {
        reset();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(Files.newInputStream(csvPath), charset))) {

            skipBom(reader);
            // найденный разделитель
            char separator = detectSeparator(reader);
            checkHeader(reader, separator);

            CsvToBean<StudentCard> csvToBean = new CsvToBeanBuilder<StudentCard>(reader)
                    .withType(StudentCard.class)
                    .withSeparator(separator)
                    .withIgnoreLeadingWhiteSpace(true)
                    .withIgnoreEmptyLine(true)
                    .withThrowExceptions(false)
                    .build();

            List<StudentCard> cards = csvToBean.parse();
            readRecords = cards.size();
            cards.forEach(this::classify);

            for (CsvException e : csvToBean.getCapturedExceptions()) {
                addProblem("", "Строка " + e.getLineNumber(),
                        "Строка пропущена при чтении: " + e.getMessage());
            }
        }

        int total = group1.size() + group2.size() + group3.size() + group4.size();
        if (total + skippedRecords != readRecords) {
            addProblem("", "Целостность", "Сумма групп (" + total + ") + отброшенные ("
                    + skippedRecords + ") != прочитано (" + readRecords + ")");
        }
    }

    private void reset() {
        group1.clear();
        group2.clear();
        group3.clear();
        group4.clear();
        problems.clear();
        readRecords = 0;
        skippedRecords = 0;
    }


    private void classify(StudentCard c) {
        String uid = trim(c.uid);
        if (uid.isEmpty()) {
            addProblem("", "UID", "Запись без UID пропущена (номер билета: " + trim(c.ticketNumber) + ")");
            skippedRecords++;
            return;
        }
        if (isDuplicate(uid)) {
            addProblem(uid, "UID", "Дубль UID, повторная запись пропущена");
            skippedRecords++;
            return;
        }

        checkInt(uid, "Курс", c.course);
        checkDate(uid, "Дата отчисления", c.expulsionDate);
        checkDate(uid, "Дата восстановления", c.restoreDate);

        String vuzId = trim(c.vuzIsId);
        if (!vuzId.isEmpty()) {
            try {
                group1.put(uid, Long.parseLong(vuzId));                                   // 1
            } catch (NumberFormatException e) {
                addProblem(uid, "ИД ИС ВУЗа", "Не число ('" + vuzId + "'), запись пропущена");
                skippedRecords++;
            }
        } else if (!trim(c.snils).isEmpty()) {
            group2.put(uid, trim(c.snils));                                               // 2
        } else if (!trim(c.dulJson).isEmpty()) {
            group3.put(uid, trim(c.dulJson));                                             // 3
        } else {
            group4.put(uid, trim(c.ticketNumber) + normalizeDate(uid, c.issueDate));      // 4
        }
    }

    private boolean isDuplicate(String uid) {
        return group1.containsKey(uid) || group2.containsKey(uid)
                || group3.containsKey(uid) || group4.containsKey(uid);
    }


    private static void skipBom(BufferedReader r) throws IOException {
        r.mark(1);
        if (r.read() != 0xFEFF) {
            r.reset();
        }
    }

    private static char detectSeparator(BufferedReader r) throws IOException {
        r.mark(1 << 16);
        String header = r.readLine();
        r.reset();
        if (header == null) {
            throw new IOException("Файл пустой");
        }
        int commas = count(header, ','), semis = count(header, ';'), tabs = count(header, '\t');
        if (semis > commas && semis >= tabs) return ';';
        if (tabs > commas && tabs > semis) return '\t';
        return ',';
    }

    private static void checkHeader(BufferedReader r, char sep) throws IOException, CsvException {
        r.mark(1 << 16);
        String line = r.readLine();
        r.reset();

        String[] cols;
        try (CSVReader headerReader = new CSVReaderBuilder(new StringReader(line))
                .withCSVParser(new CSVParserBuilder().withSeparator(sep).build())
                .build()) {
            cols = headerReader.readNext();
        }

        Set<String> present = new HashSet<>();
        for (String c : cols) {
            present.add(c.trim());
        }
        List<String> missing = new ArrayList<>(REQUIRED_COLUMNS);
        missing.removeAll(present);
        if (!missing.isEmpty()) {
            throw new IOException("В файле нет обязательных колонок: " + missing
                    + " (найдены: " + present + "). Проверьте разделитель и кодировку.");
        }
    }


    private static int count(String s, char ch) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == ch) n++;
        }
        return n;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private void checkInt(String uid, String field, String value) {
        if (trim(value).isEmpty()) return;
        try {
            Integer.parseInt(trim(value));
        } catch (NumberFormatException e) {
            addProblem(uid, field, "Не число ('" + value + "')");
        }
    }

    private void checkDate(String uid, String field, String value) {
        if (trim(value).isEmpty()) return;
        try {
            LocalDate.parse(trim(value));
        } catch (DateTimeParseException e) {
            addProblem(uid, field, "Не дата в формате yyyy-MM-dd ('" + value + "')");
        }
    }

    private String normalizeDate(String uid, String value) {
        String t = trim(value);
        if (t.isEmpty()) return "";
        try {
            return LocalDate.parse(t).toString();
        } catch (DateTimeParseException e) {
            addProblem(uid, "Дата выдачи студ. билета",
                    "Не дата в формате yyyy-MM-dd ('" + value + "'), взята как есть");
            return t;
        }
    }

    private void addProblem(String uid, String field, String message) {
        problems.add(new Problem(uid, field, message));
    }


    /**
     * Общая запись: BOM + строка заголовков + строки данных, разделитель ';'.
     */
    private static void writeRows(Path out, String[] header, Collection<String[]> rows) throws IOException {
        Path parent = out.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);   // создаст папку, если ее еще нет
        }
        try (Writer writer = Files.newBufferedWriter(out, StandardCharsets.UTF_8);
             CSVWriter csv = new CSVWriter(writer, ';',
                     CSVWriter.DEFAULT_QUOTE_CHARACTER,
                     CSVWriter.DEFAULT_ESCAPE_CHARACTER,
                     CSVWriter.DEFAULT_LINE_END)) {

            writer.write('\uFEFF');            // BOM, чтобы Excel правильно открыл UTF-8
            csv.writeNext(header);
            for (String[] row : rows) {
                csv.writeNext(row);
            }
        }
    }



    public void writeProblemsCsv(Path out) throws IOException {
        List<String[]> rows = new ArrayList<>(problems.size());
        int n = 1;
        for (Problem p : problems) {
            rows.add(new String[]{String.valueOf(n++), p.uid(), p.field(), p.message()});
        }
        writeRows(out, new String[]{"№", "UID студенческого билета", "Поле", "Описание проблемы"}, rows);
    }

    // запись в Oracle SQL

    private static final String TARGET_TABLE = "UNIVERSE.STUD_UUID";
    private static final String NL = System.lineSeparator();

    /** Oracle: сумма столбцов всех INTO в INSERT ALL <= 999, у нас 2 столбца -> максимум 499 строк. */
    private static final int MAX_ROWS_PER_INSERT_ALL = 499;

    private int rowsPerStatement = 300;   // сколько INTO в одном INSERT ALL
    private int rowsPerFile = 5000;       // сколько строк данных в одном .txt файле

    public void setBatching(int rowsPerStatement, int rowsPerFile) {
        if (rowsPerStatement < 1 || rowsPerStatement > MAX_ROWS_PER_INSERT_ALL) {
            throw new IllegalArgumentException(
                    "rowsPerStatement должен быть от 1 до " + MAX_ROWS_PER_INSERT_ALL);
        }
        if (rowsPerFile < rowsPerStatement) {
            throw new IllegalArgumentException("rowsPerFile не может быть меньше rowsPerStatement");
        }
        this.rowsPerStatement = rowsPerStatement;
        this.rowsPerFile = rowsPerFile;
    }

    /** Строковый литерал Oracle: значение в одинарных кавычках, внутренние кавычки удваиваются. */
    private static String sqlLiteral(Object value) {
        return "'" + String.valueOf(value).replace("'", "''") + "'";
    }

    /**
     * Записывает одну группу в один или несколько .txt файлов.
     * Возвращает список созданных файлов (для пустой группы список пуст, файлы не создаются).
     */
    private <V> List<Path> writeGroupSql(Path dir, String baseName, Map<String, V> group) throws IOException {
        List<Path> written = new ArrayList<>();
        if (group.isEmpty()) {
            return written;
        }
        Files.createDirectories(dir);

        // Сортировка по UID, чтобы файлы были одинаковыми при каждом запуске
        List<Map.Entry<String, V>> entries = new ArrayList<>(new TreeMap<>(group).entrySet());

        int part = 0;
        for (int fileStart = 0; fileStart < entries.size(); fileStart += rowsPerFile) {
            int fileEnd = Math.min(fileStart + rowsPerFile, entries.size());
            part++;
            Path file = dir.resolve(String.format("%s_part%03d.txt", baseName, part));

            try (BufferedWriter w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                w.write("SET DEFINE OFF;" + NL);   // чтобы символ '&' в данных не считался подстановкой

                for (int s = fileStart; s < fileEnd; s += rowsPerStatement) {
                    int e = Math.min(s + rowsPerStatement, fileEnd);

                    w.write("INSERT ALL" + NL);
                    for (int i = s; i < e; i++) {
                        Map.Entry<String, V> entry = entries.get(i);
                        w.write("  INTO " + TARGET_TABLE + " (UUID, LICHNOE_DELO_STUDENTA_ID) VALUES ("
                                + sqlLiteral(entry.getKey()) + "," + sqlLiteral(entry.getValue()) + ")" + NL);
                    }
                    w.write("SELECT 1 FROM DUAL;" + NL + NL);
                }
                w.write("COMMIT;" + NL);
            }
            written.add(file);
        }
        return written;
    }

    /** Записывает SQL-файлы всех четырех групп в папку dir. */
    public List<Path> writeAllSql(Path dir) throws IOException {
        List<Path> all = new ArrayList<>();
        all.addAll(writeGroupSql(dir, "group1_vuz_id", group1));
        all.addAll(writeGroupSql(dir, "group2_snils", group2));
        all.addAll(writeGroupSql(dir, "group3_dul", group3));
        all.addAll(writeGroupSql(dir, "group4_number_date", group4));
        return all;
    }



    public Map<String, Long> getGroup1() {
        return group1;
    }

    public Map<String, String> getGroup2() {
        return group2;
    }

    public Map<String, String> getGroup3() {
        return group3;
    }

    public Map<String, String> getGroup4() {
        return group4;
    }

    public List<Problem> getProblems() {
        return problems;
    }

    public int getReadRecords() {
        return readRecords;
    }

}