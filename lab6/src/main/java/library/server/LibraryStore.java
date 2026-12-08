package library.server;

import library.*;
import org.springframework.stereotype.Component;

// singleton-бин владеет собственным деревом; готовый импорт заменяет его целиком
@Component
public class LibraryStore {
    BstStore<String, Book> tree;
    public LibraryStore() { this(new BstStore<>()); }
    public LibraryStore(BstStore<String, Book> tree) { this.tree = tree; }
}
