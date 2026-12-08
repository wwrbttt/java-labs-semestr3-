package library.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

// сервер запускается самостоятельно или из init окна пятой лабораторной
@SpringBootApplication
public class ServerApp {
    // для api не разрешаем неявно превращать строки в числа или логические значения
    @org.springframework.context.annotation.Bean
    org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer strictJson() {
        return builder -> builder.featuresToDisable(com.fasterxml.jackson.databind.MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .featuresToEnable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    public static void main(String[] args) { SpringApplication.run(ServerApp.class, args); }
}
