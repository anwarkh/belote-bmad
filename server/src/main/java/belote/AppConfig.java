package belote;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import belote.app.Clock;
import belote.app.ExecutorScheduler;
import belote.app.Scheduler;

/** Composition root for the application layer: the clock and the shared scheduler (AD-5). */
@Configuration
public class AppConfig {

    @Bean
    public Clock clock() {
        return Clock.system();
    }

    @Bean(destroyMethod = "close")
    public Scheduler scheduler() {
        return new ExecutorScheduler();
    }
}
