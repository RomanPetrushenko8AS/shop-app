import java.nio.file.Path;
import java.util.List;

public class Main {
    public static void main(String[] args) throws Exception {
        StudentCardGrouper g = new StudentCardGrouper();
        g.process(Path.of("путь до файла\\UID актуальный студенческих билетов_ТПУ.csv"));

        List<Path> files = g.writeAllSql(Path.of("output"));
        g.writeProblemsCsv(Path.of("output", "problems.csv"));

        System.out.println("Прочитано записей: " + g.getReadRecords());
        System.out.println("Группа 1: " + g.getGroup1().size());
        System.out.println("Группа 2: " + g.getGroup2().size());
        System.out.println("Группа 3: " + g.getGroup3().size());
        System.out.println("Группа 4: " + g.getGroup4().size());
        System.out.println("Проблем: " + g.getProblems().size());
        System.out.println("SQL-файлов создано: " + files.size());
        files.forEach(f -> System.out.println("  " + f));
    }
}