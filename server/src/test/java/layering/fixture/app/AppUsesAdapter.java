package layering.fixture.app;

import layering.fixture.adapters.SomeAdapter;

/** Planted violation: the application layer must not depend on an adapter. */
public class AppUsesAdapter {

    SomeAdapter adapter;
}
