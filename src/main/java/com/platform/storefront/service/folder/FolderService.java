package com.platform.storefront.service.folder;

import com.platform.storefront.domain.folder.FolderIds;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.repositories.FolderRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class FolderService {

    private final FolderRepository folderRepository;

    public List<FolderItem> readTree() {
        return folderRepository.findAll();
    }

    public String ensureChain(String parentId, List<String> segments) {
        if (segments.isEmpty()) {
            throw new IllegalArgumentException("A folder chain needs at least one segment under " + parentId);
        }
        var currentParentId = parentId;
        for (var segment : segments) {
            currentParentId = ensureFolder(currentParentId, segment);
        }
        return currentParentId;
    }

    private String ensureFolder(String parentId, String name) {
        var folder = new FolderItem(FolderIds.of(parentId, name), name, parentId);
        if (folderRepository.createIfAbsent(folder)) {
            log.atInfo()
                    .addKeyValue("event", LogEvent.FOLDER_CREATED)
                    .addKeyValue("folderId", folder.getFolderId())
                    .addKeyValue("parentId", parentId)
                    .log("Folder created");
        }
        return folder.getFolderId();
    }
}
