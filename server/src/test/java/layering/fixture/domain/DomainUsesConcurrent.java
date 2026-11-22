package layering.fixture.domain;

import java.util.concurrent.ConcurrentHashMap;

/** Planted violation: the domain must not use java.util.concurrent. */
public class DomainUsesConcurrent {

    ConcurrentHashMap<String, Integer> counts = new ConcurrentHashMap<>();
}
