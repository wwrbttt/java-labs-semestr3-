package library.server;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import static org.junit.jupiter.api.Assertions.*;

class RequestLimitTest {
    // размер из content-length проверяется до передачи запроса контроллеру
    @Test void rejectsKnownOversizedBodyBeforeController() throws Exception {
        MockHttpServletRequest request=new MockHttpServletRequest(){@Override public long getContentLengthLong(){return BookService.MAX_BODY+1L;}};
        MockHttpServletResponse response=new MockHttpServletResponse();AtomicBoolean called=new AtomicBoolean();
        new RequestLimit().doFilter(request,response,(req,res)->called.set(true));
        assertEquals(413,response.getStatus());assertFalse(called.get());
    }

    // ограничение сохраняется и для потока без заранее известной длины
    @Test void rejectsOversizedChunkedBodyWhileReading() {
        MockHttpServletRequest request=new MockHttpServletRequest(){@Override public long getContentLengthLong(){return -1;}};
        request.setContent(new byte[BookService.MAX_BODY+1]);
        ApiException error=assertThrows(ApiException.class,()->new RequestLimit().doFilter(request,new MockHttpServletResponse(),
            (req,res)->req.getInputStream().readAllBytes()));
        assertEquals(413,error.status);
    }
}
