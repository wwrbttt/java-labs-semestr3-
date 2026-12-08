package library.serialization;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.file.Path;

public class JsonBookSerializer implements Serializer<LibraryData> {
    // jackson читает и записывает json; настройки запрещают неоднозначные данные
    private ObjectMapper mapper = JsonMapper.builder()
        .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
        .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
        .build();

    @Override
    // возвращает расширение json
    public String format() { return "json"; }

    @Override
    // проверяет данные и записывает их в json через jackson
    public void save(LibraryData data, Path file) throws IOException {
        // ошибочные данные не должны попасть в файл
        data.validate();
        try {
            FileAccess.write(file, temporary -> mapper.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), data));
        } catch (FormatException e) { throw e; }
        catch (IOException e) { throw new FormatException(FormatError.IO_ERROR, "Не удалось сохранить JSON: " + e.getMessage(), e); }
    }

    @Override
    // читает json через jackson и проверяет полученные данные
    public LibraryData load(Path file) throws IOException {
        try {
            FileAccess.checkSize(file);
            // jackson создаёт librarydata и заполняет его поля из json
            LibraryData data = mapper.readValue(file.toFile(), LibraryData.class);
            if (data == null) throw new FormatException(FormatError.MALFORMED_FILE, "Вместо библиотеки записан null");
            // проверяем прочитанные значения до передачи их в приложение
            data.validate();
            return data;
        } catch (FormatException e) { throw e; }
        catch (JsonProcessingException e) {
            throw new FormatException(FormatError.MALFORMED_FILE, "Неверный JSON: " + e.getOriginalMessage(), e);
        } catch (IOException e) {
            throw new FormatException(FormatError.IO_ERROR, "Не удалось прочитать JSON: " + e.getMessage(), e);
        }
    }
}
