package library.server;

import java.io.IOException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

// ограничение действует и для запросов без content-length
@Component
public class RequestLimit extends OncePerRequestFilter {
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getContentLengthLong() > BookService.MAX_BODY) {
            response.setStatus(413); response.setContentType("application/problem+json"); response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"status\":413,\"title\":\"Слишком большой запрос\",\"detail\":\"Размер тела превышает 32 МБ\",\"code\":\"TOO_LARGE\"}");
            return;
        }
        HttpServletRequestWrapper limited = new HttpServletRequestWrapper(request) {
            @Override public ServletInputStream getInputStream() throws IOException {
                ServletInputStream original = request.getInputStream();
                return new ServletInputStream() {
                    private long count;
                    private void add(int n) {
                        if (n > 0 && (count += n) > BookService.MAX_BODY) throw new ApiException(413, "TOO_LARGE", "Размер тела превышает 32 МБ");
                    }
                    @Override public int read() throws IOException { int value=original.read(); if(value!=-1)add(1); return value; }
                    @Override public int read(byte[] bytes, int offset, int length) throws IOException { int n=original.read(bytes,offset,length);add(n);return n; }
                    @Override public boolean isFinished() { return original.isFinished(); }
                    @Override public boolean isReady() { return original.isReady(); }
                    @Override public void setReadListener(ReadListener listener) { original.setReadListener(listener); }
                };
            }
        };
        chain.doFilter(limited, response);
    }
}
