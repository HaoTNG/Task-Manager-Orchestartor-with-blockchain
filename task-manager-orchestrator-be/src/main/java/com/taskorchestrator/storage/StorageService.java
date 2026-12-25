package com.taskorchestrator.storage;

import java.io.IOException;
import java.nio.file.Path;

public interface StorageService {

    String store(byte[] content) throws IOException;

    Path resolve(String storageKey);

    void delete(String storageKey) throws IOException;
}
