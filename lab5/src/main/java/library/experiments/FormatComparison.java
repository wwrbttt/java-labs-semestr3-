package library.experiments;

import java.util.Locale;

public class FormatComparison {
    public int books;
    public int repeats;
    public String[] formats = {"JSON", "BIN"};
    // индекс 0 относится к json, индекс 1 — к bin
    public long[] bytes = new long[2];
    public double[] saveMs = new double[2];
    public double[] loadMs = new double[2];
    public String jsonPreview;
    public String binaryPreview;

    // готовим текст таблицы для сохранения в csv
    public String csv() {
        StringBuilder result = new StringBuilder("format;books;repeats;bytes;save_ms;load_ms\n");
        for (int i = 0; i < formats.length; i++) {
            result.append(String.format(Locale.ROOT, "%s;%d;%d;%d;%.3f;%.3f%n",
                formats[i], books, repeats, bytes[i], saveMs[i], loadMs[i]));
        }
        return result.toString();
    }

    // собирает результаты и пояснения в читаемый текст
    public String text() {
        StringBuilder result = new StringBuilder("Сравнение форматов на " + books + " книгах. Повторов: " + repeats + ".\n");
        for (int i = 0; i < formats.length; i++) {
            result.append(String.format(Locale.ROOT, "%s: %d байт; сохранение %.3f мс; загрузка %.3f мс.%n",
                formats[i], bytes[i], saveMs[i], loadMs[i]));
        }
        result.append("\nСреднее время одной полной записи или чтения файла, включая проверку данных.\n");
        result.append("Создание книг, восстановление BST и обновление окна не входят в замер.\n");
        result.append("Перед замерами выполнен прогрев. JSON и BIN проверяются последовательно.\n");
        result.append("Это учебный эксперимент; время зависит от компьютера, JVM и файлового кэша.\n");
        result.append("\nJSON — текст UTF-8 с именами полей, его можно прочитать в редакторе.\n");
        result.append("BIN — стандартная сериализация Java: описание классов и значения; ниже первые байты в hex.\n");
        return result.toString();
    }
}
