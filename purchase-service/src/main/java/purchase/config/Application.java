package purchase.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;

@EntityScan(basePackages = "purchase.persistence")
@SpringBootApplication(scanBasePackages = "purchase")
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}