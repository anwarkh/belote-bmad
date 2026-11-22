package layering.fixture.domain;

/** Planted violation: the domain must not use threads. */
public class DomainUsesThread {

    Thread worker;
}
