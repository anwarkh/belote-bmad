package layering.fixture.app;

import tools.jackson.databind.ObjectMapper;

/** Planted violation: the application layer must not use Jackson. */
public class AppUsesJackson {

    ObjectMapper mapper;
}
