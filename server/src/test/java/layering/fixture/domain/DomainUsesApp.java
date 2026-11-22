package layering.fixture.domain;

import layering.fixture.app.AppService;

/** Planted violation: a domain class that depends on the application layer. */
public class DomainUsesApp {

    AppService service;
}
