package library.client;

import library.api.LibraryAccess;

// окно использует этот интерфейс, не обращаясь к http и json напрямую
public interface ApiClient extends LibraryAccess { }
