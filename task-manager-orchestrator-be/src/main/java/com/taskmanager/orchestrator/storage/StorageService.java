package com.taskmanager.orchestrator.storage;

import java.io.IOException;
import java.nio.file.Path;
import org.springframework.web.multipart.MultipartFile;

public interface StorageService {
    String store(MultipartFile file) throws IOException;
    Path resolve(String storageKey);
    void delete(String storageKey) throws IOException;
}
