package layering.fixture.app;

import org.springframework.context.ApplicationContext;

/** Planted violation: the application layer must not use Spring. */
public class AppUsesSpring {

    ApplicationContext context;
}
