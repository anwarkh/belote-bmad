package belote;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import belote.app.Clock;
import belote.app.ExecutorScheduler;
import belote.app.Scheduler;
import belote.app.lobby.LobbyActor;

/** Composition root for the application layer: the clock, the shared scheduler (AD-5) and the lobby (AD-8). */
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

    /** Started on creation; on shutdown it handles what is already queued, then its thread ends. */
    @Bean(destroyMethod = "stop")
    public LobbyActor lobbyActor(Clock clock, Scheduler scheduler) {
        LobbyActor lobby = new LobbyActor(clock, scheduler);
        lobby.start();
        return lobby;
    }
}
