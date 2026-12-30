package buzz.practise.inventory.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Correlation-Id";
    public static final String VERSION_HEADER = "X-App-Version";
    public static final String MDC_KEY = "correlationId";
    private static final Pattern SAFE_CORRELATION_ID = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");

    private final String appVersion;

    public CorrelationIdFilter(@Value("${app.version:dev}") String appVersion) {
        this.appVersion = appVersion;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String incoming = request.getHeader(HEADER);
        String trimmed = incoming != null ? incoming.trim() : null;
        String corrId = (trimmed != null && SAFE_CORRELATION_ID.matcher(trimmed).matches())
            ? trimmed
            : UUID.randomUUID().toString();
        MDC.put(MDC_KEY, corrId);
        response.setHeader(HEADER, corrId);
        response.setHeader(VERSION_HEADER, appVersion);
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }
}
