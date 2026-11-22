package layering.fixture.domain;

import java.util.logging.Logger;

/** Planted violation: the domain must not use java.util.logging. */
public class DomainUsesLogging {

    Logger logger;
}
