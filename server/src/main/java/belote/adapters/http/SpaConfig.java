package belote.adapters.http;

import java.io.IOException;
import java.util.Set;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Serves the React build from {@code classpath:/static/} and falls back to {@code index.html}
 * for every other GET (SPA routes such as {@code /t/{tableId}}), except the reserved routes.
 * The default Spring Boot static mapping is disabled ({@code spring.web.resources.add-mappings=false}).
 */
@Configuration
public class SpaConfig implements WebMvcConfigurer {

    private static final String STATIC_ROOT = "static/";
    private static final Set<String> RESERVED = Set.of("ws", "admin", "health");

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/" + STATIC_ROOT)
                .resourceChain(true)
                .addResolver(new SpaFallbackResolver());
    }

    private static final class SpaFallbackResolver extends PathResourceResolver {
        @Override
        protected Resource getResource(String resourcePath, Resource location) throws IOException {
            String firstSegment = resourcePath.split("/", 2)[0];
            if (RESERVED.contains(firstSegment)) {
                return null;
            }
            if (!resourcePath.isEmpty()) {
                Resource requested = super.getResource(resourcePath, location);
                if (requested != null) {
                    return requested;
                }
            }
            Resource index = new ClassPathResource(STATIC_ROOT + "index.html");
            return index.exists() ? index : null;
        }
    }
}
