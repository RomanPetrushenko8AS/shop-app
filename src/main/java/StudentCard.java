import com.opencsv.bean.CsvBindByName;

public class StudentCard {
    @CsvBindByName(column = "UID студенческого билета")
    public String uid;

    @CsvBindByName(column = "СНИЛС")
    public String snils;

    @CsvBindByName(column = "Номер студ. билета")
    public String ticketNumber;

    @CsvBindByName(column = "Дата выдачи студ. билета")
    public String issueDate;

    @CsvBindByName(column = "Код специальности")
    public String specialtyCode;

    @CsvBindByName(column = "Образовательная программа")
    public String program;

    @CsvBindByName(column = "Курс")
    public String course;

    @CsvBindByName(column = "Реквизиты ДУЛа")
    public String dulJson;

    @CsvBindByName(column = "Дата отчисления")
    public String expulsionDate;

    @CsvBindByName(column = "Дата восстановления")
    public String restoreDate;

    @CsvBindByName(column = "ИД ИС ВУЗа")
    public String vuzIsId;

    @CsvBindByName(column = "Статус отправки на Витрину студенческого билета")
    public String showcaseStatus;

    @CsvBindByName(column = "Наличие записи ГИР ВУ")
    public String girVuPresence;

    @CsvBindByName(column = "Статус отправки записи ГИР ВУ")
    public String girVuSendStatus;

    @CsvBindByName(column = "Статус студенческого билета")
    public String cardStatus;
}