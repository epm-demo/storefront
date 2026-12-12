package com.platform.storefront.service.folder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.platform.storefront.domain.folder.FolderIds;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.repositories.FolderRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FolderServiceTest {

    private static final String GROCERY_ID = "0b7e4f2a-1c3d-4e5f-8a9b-6c7d8e9f0a1b";

    @Mock
    private FolderRepository folderRepository;

    @InjectMocks
    private FolderService folderService;

    @Test
    void readTree_shouldReturnAllFolders_whenFoldersStored() {
        var folders = List.of(new FolderItem(GROCERY_ID, "Grocery", "root"));
        when(folderRepository.findAll()).thenReturn(folders);

        var tree = folderService.readTree();

        assertThat(tree).isEqualTo(folders);
    }

    @Test
    void ensureChain_shouldCreateEachSegmentUnderPrevious_whenPathIsNew() {
        when(folderRepository.createIfAbsent(any())).thenReturn(true);

        folderService.ensureChain(GROCERY_ID, List.of("Oils", "Sunflower"));

        var oilsId = FolderIds.of(GROCERY_ID, "Oils");
        var created = ArgumentCaptor.forClass(FolderItem.class);
        verify(folderRepository, times(2)).createIfAbsent(created.capture());
        assertThat(created.getAllValues())
                .extracting(FolderItem::getName, FolderItem::getParentId)
                .containsExactly(tuple("Oils", GROCERY_ID),
                        tuple("Sunflower", oilsId));
    }

    @Test
    void ensureChain_shouldReturnDeepestFolderId_whenPathIsNew() {
        when(folderRepository.createIfAbsent(any())).thenReturn(true);

        var chain = folderService.ensureChain(GROCERY_ID, List.of("Oils", "Sunflower"));

        assertThat(chain).isEqualTo(
                new FolderChain(FolderIds.of(FolderIds.of(GROCERY_ID, "Oils"), "Sunflower"), true));
    }

    @Test
    void ensureChain_shouldReturnExistingFolderId_whenFolderAlreadyExists() {
        when(folderRepository.createIfAbsent(any())).thenReturn(false);

        var chain = folderService.ensureChain(GROCERY_ID, List.of("Oils"));

        assertThat(chain).isEqualTo(new FolderChain(FolderIds.of(GROCERY_ID, "Oils"), false));
    }

    @Test
    void ensureChain_shouldReportCreated_whenOnlyDeepestSegmentIsNew() {
        when(folderRepository.createIfAbsent(any())).thenReturn(false, true);

        var chain = folderService.ensureChain(GROCERY_ID, List.of("Oils", "Sunflower"));

        assertThat(chain.created()).isTrue();
    }

    @Test
    void ensureChain_shouldThrow_whenNoSegments() {
        var noSegments = List.<String>of();

        assertThatThrownBy(() -> folderService.ensureChain(GROCERY_ID, noSegments))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(GROCERY_ID);
        verifyNoInteractions(folderRepository);
    }
}
