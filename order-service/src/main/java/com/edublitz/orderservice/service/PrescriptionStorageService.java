package com.edublitz.orderservice.service;

import com.mongodb.client.gridfs.model.GridFSFile;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.gridfs.GridFsResource;
import org.springframework.data.mongodb.gridfs.GridFsTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class PrescriptionStorageService {

    private final GridFsTemplate gridFsTemplate;

    private static final long MAX_FILE_SIZE = 10 * 1024 * 1024;

    private static final Set<String> ALLOWED_TYPES = Set.of(
            "application/pdf",
            "image/jpeg",
            "image/png"
    );

    // Upload prescription
    public String upload(MultipartFile file) throws IOException {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Prescription file is required");
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("File size must not exceed 10 MB");
        }

        if (!ALLOWED_TYPES.contains(file.getContentType())) {
            throw new IllegalArgumentException(
                    "Only PDF, JPG and PNG files are allowed"
            );
        }

        ObjectId fileId = gridFsTemplate.store(
                file.getInputStream(),
                file.getOriginalFilename(),
                file.getContentType()
        );

        return fileId.toHexString();
    }

    // Download prescription
    public GridFsResource download(String fileId) throws IOException {

        if (!ObjectId.isValid(fileId)) {
            throw new IllegalArgumentException("Invalid prescription file ID");
        }

        GridFSFile gridFSFile = gridFsTemplate.findOne(
                Query.query(
                        Criteria.where("_id").is(new ObjectId(fileId))
                )
        );

        if (gridFSFile == null) {
            throw new IllegalArgumentException("Prescription file not found");
        }

        return gridFsTemplate.getResource(gridFSFile);
    }
}