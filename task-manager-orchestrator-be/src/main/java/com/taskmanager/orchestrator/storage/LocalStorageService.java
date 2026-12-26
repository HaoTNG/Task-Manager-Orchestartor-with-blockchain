package com.taskmanager.orchestrator.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class LocalStorageService implements StorageService {
    private final Path root;
    public LocalStorageService(@Value("${app.storage.directory}") String directory) throws IOException {
        root=Path.of(directory).toAbsolutePath().normalize(); Files.createDirectories(root);
    }
    @Override public String store(MultipartFile file) throws IOException {
        if(file.isEmpty()||file.getSize()>25L*1024*1024) throw new IllegalArgumentException("Attachment must be between 1 byte and 25 MiB");
        String key=UUID.randomUUID().toString(); Path destination=resolve(key);
        try(var input=file.getInputStream()) { Files.copy(input,destination); }
        return key;
    }
    @Override public Path resolve(String key) {
        if(key==null||!key.matches("[0-9a-fA-F-]{36}")) throw new IllegalArgumentException("Invalid storage key");
        Path path=root.resolve(key).normalize(); if(!path.startsWith(root)) throw new IllegalArgumentException("Invalid storage key"); return path;
    }
    @Override public void delete(String key)throws IOException { Files.deleteIfExists(resolve(key)); }
}
