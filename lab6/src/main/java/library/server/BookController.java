package library.server;

import java.net.URI;
import library.api.*;
import library.serialization.*;
import library.experiments.FormatComparison;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

// контроллер переводит http-запросы в вызовы сервиса, не управляя деревом
@RestController
@RequestMapping("/api")
public class BookController {
    private final BookService service;
    public BookController(BookService service) { this.service = service; }

    @GetMapping("/books")
    public BookData[] all(@RequestParam(required=false) String title, @RequestParam(required=false) String author,
            @RequestParam(required=false) String genre, @RequestParam(required=false) String type,
            @RequestParam(required=false) Integer year, @RequestParam(required=false) Boolean onLoan) throws Exception {
        return service.view(filter(title, author, genre, type, year, onLoan)).books;
    }

    @GetMapping("/view")
    public LibraryView view(@RequestParam(required=false) String title, @RequestParam(required=false) String author,
            @RequestParam(required=false) String genre, @RequestParam(required=false) String type,
            @RequestParam(required=false) Integer year, @RequestParam(required=false) Boolean onLoan) throws Exception {
        return service.view(filter(title, author, genre, type, year, onLoan));
    }

    @GetMapping("/books/search") public LibraryView search(@RequestParam String title) { return service.search(title); }
    @GetMapping("/books/range") public LibraryView range(@RequestParam String from, @RequestParam String to) { return service.range(from, to); }
    @GetMapping("/books/last") public LibraryView last(@RequestParam int k) { return service.last(k); }
    @GetMapping("/books/{isbn}") public BookData one(@PathVariable String isbn) { return service.one(isbn); }

    @PostMapping("/books")
    public ResponseEntity<BookData> create(@RequestBody BookData book) throws Exception {
        BookData created = service.create(book);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().pathSegment(created.isbn).build().encode().toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/books/{isbn}") public BookData update(@PathVariable String isbn, @RequestBody BookData book) throws Exception { return service.update(isbn, book); }
    @DeleteMapping("/books/{isbn}") public ResponseEntity<Void> delete(@PathVariable String isbn) { service.delete(isbn); return ResponseEntity.noContent().build(); }

    @PostMapping("/import/check") public ImportInfo check(@RequestParam String format, @RequestBody byte[] bytes) throws Exception { return service.preview(format, bytes); }
    @PostMapping("/import") public ImportInfo load(@RequestParam String format, @RequestParam(defaultValue="false") boolean migrate, @RequestBody byte[] bytes) throws Exception { return service.importFile(format, bytes, migrate); }

    @PostMapping("/export")
    public ResponseEntity<byte[]> save(@RequestParam String format, @RequestParam(defaultValue="3") int version) throws Exception {
        byte[] bytes = service.exportFile(format, version);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=library." + format).body(bytes);
    }

    @PostMapping("/generate") public ResponseEntity<Void> generate(@RequestParam int count) { service.generate(count); return ResponseEntity.noContent().build(); }
    @PostMapping("/experiments/tree") public ExperimentData benchmark() { return service.benchmark(); }
    @PostMapping("/experiments/race") public ExperimentData race() { return service.race(); }
    @PostMapping("/experiments/formats") public FormatComparison formats() throws Exception { return service.compareFormats(); }

    // поля фильтра заполняются явно, без зависимости от правил java-bean binding
    private BookFilter filter(String title, String author, String genre, String type, Integer year, Boolean onLoan) {
        BookFilter filter = new BookFilter(); filter.title=title; filter.author=author; filter.genre=genre;
        filter.type=type; filter.year=year; filter.onLoan=onLoan; return filter;
    }
}
