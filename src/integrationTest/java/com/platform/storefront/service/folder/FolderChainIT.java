package com.platform.storefront.service.folder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.platform.storefront.domain.folder.FolderIds;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.repositories.FolderRepository;
import com.platform.storefront.support.IntegrationTest;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class FolderChainIT extends IntegrationTest {

    private static final String STATIONERY = "Stationery";
    private static final String NOTEBOOKS = "Notebooks";
    private static final String STATIONERY_ID = FolderIds.of(Folders.ROOT_ID, STATIONERY);
    private static final int RACERS = 2;
    private static final long RACE_TIMEOUT_SECONDS = 10;

    @Autowired
    private FolderService folderService;

    @Autowired
    private FolderRepository folderRepository;

    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        executor = Executors.newFixedThreadPool(RACERS);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    @Test
    void ensureChain_shouldCreateOneFolder_whenTwoProposalsRaceForSameNewFolder() throws Exception {
        var start = new CountDownLatch(1);
        var first = executor.submit(() -> ensureChainAfter(start));
        var second = executor.submit(() -> ensureChainAfter(start));

        start.countDown();

        assertThat(List.of(resultOf(first), resultOf(second))).containsOnly(STATIONERY_ID);
        assertThat(folderRepository.findAll())
                .extracting(FolderItem::getFolderId, FolderItem::getName, FolderItem::getParentId)
                .containsExactly(tuple(STATIONERY_ID, STATIONERY, Folders.ROOT_ID));
    }

    @Test
    void ensureChain_shouldReuseExistingFolders_whenPathPartlyExists() {
        var existing = new FolderItem(STATIONERY_ID, STATIONERY, Folders.ROOT_ID);
        folderRepository.createIfAbsent(existing);
        var notebooksId = FolderIds.of(STATIONERY_ID, NOTEBOOKS);

        var chain = folderService.ensureChain(Folders.ROOT_ID, List.of("  stationery ", NOTEBOOKS));

        assertThat(chain).isEqualTo(new FolderChain(notebooksId, true));
        assertThat(folderRepository.findAll())
                .extracting(FolderItem::getFolderId, FolderItem::getName, FolderItem::getParentId)
                .containsExactlyInAnyOrder(
                        tuple(STATIONERY_ID, STATIONERY, Folders.ROOT_ID),
                        tuple(notebooksId, NOTEBOOKS, STATIONERY_ID));
    }

    private String ensureChainAfter(CountDownLatch start) throws InterruptedException {
        start.await();
        return folderService.ensureChain(Folders.ROOT_ID, List.of(STATIONERY)).folderId();
    }

    private static String resultOf(Future<String> racer) throws Exception {
        return racer.get(RACE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }
}
