package com.mynx.myca500.patient_forms.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mynx.myca500.patient_forms.dto.DocumentContent;
import com.mynx.myca500.patient_forms.dto.DocumentFieldRef;
import com.mynx.myca500.patient_forms.dto.FormFieldDto;
import com.mynx.myca500.patient_forms.dto.SavedComponentRequest;
import com.mynx.myca500.patient_forms.dto.SavedComponentResponse;
import com.mynx.myca500.patient_forms.entity.SavedComponent;
import com.mynx.myca500.patient_forms.exception.ApiException;
import com.mynx.myca500.patient_forms.repository.SavedComponentRepository;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SavedComponentServiceTest {

    SavedComponentRepository repo = mock(SavedComponentRepository.class);
    SavedComponentService service = new SavedComponentService(repo);
    UUID ws = UUID.randomUUID();

    @Test
    void listIncludesGlobalComponents() {
        when(repo.findAllVisibleToWorkspace(ws)).thenReturn(List.of(component(null, true, "Patient Information"),
                component(ws, false, "My Component")));

        List<SavedComponentResponse> list = service.list(ws);

        assertThat(list).extracting(SavedComponentResponse::name).containsExactly("Patient Information", "My Component");
        assertThat(list).extracting(SavedComponentResponse::global).containsExactly(true, false);
    }

    @Test
    void globalComponentCannotBeDeleted() {
        SavedComponent global = component(null, true, "Emergency Contact");
        when(repo.findVisibleToWorkspace(global.getId(), ws)).thenReturn(Optional.of(global));

        assertThatThrownBy(() -> service.delete(ws, global.getId()))
                .isInstanceOf(ApiException.class).hasMessageContaining("Global components cannot be deleted");
        verify(repo, never()).delete(any());
    }

    @Test
    void ownComponentCanBeDeleted() {
        SavedComponent own = component(ws, false, "Mine");
        when(repo.findVisibleToWorkspace(own.getId(), ws)).thenReturn(Optional.of(own));

        service.delete(ws, own.getId());

        verify(repo).delete(own);
    }

    @Test
    void createRejectsNameOfGlobalComponent() {
        when(repo.existsByGlobalTrueAndNameIgnoreCase("Patient Information")).thenReturn(true);

        assertThatThrownBy(() -> service.create(ws, new SavedComponentRequest("Patient Information", null, List.of()), "u1"))
                .isInstanceOf(ApiException.class).hasMessageContaining("already exists");
        verify(repo, never()).saveAndFlush(any());
    }

    /** The seed matches docs/commonComponent.json exactly, deserializes, and every field ref in the content exists. */
    @Test
    void seededGlobalComponentsAreValid() throws Exception {
        String sql;
        try (InputStream in = getClass().getResourceAsStream("/db/changelog/changes/015-global-components.sql")) {
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        List<String> literals = new ArrayList<>();
        Matcher m = Pattern.compile("'((?:[^']|'')*)'::jsonb").matcher(sql);
        while (m.find()) {
            literals.add(m.group(1).replace("''", "'"));
        }
        assertThat(literals).hasSize(10);

        ObjectMapper mapper = new ObjectMapper();
        JsonNode doc = mapper.readTree(Path.of("docs/commonComponent.json").toFile());
        assertThat(doc).hasSize(literals.size() / 2);
        for (int i = 0; i < literals.size(); i += 2) {
            assertThat(mapper.readTree(literals.get(i))).isEqualTo(doc.get(i / 2).get("content"));
            assertThat(mapper.readTree(literals.get(i + 1))).isEqualTo(doc.get(i / 2).get("fields"));

            DocumentContent content = mapper.readValue(literals.get(i), DocumentContent.class);
            List<FormFieldDto> fields = mapper.readValue(literals.get(i + 1), new TypeReference<>() {});
            Set<String> names = fields.stream().map(FormFieldDto::name).collect(Collectors.toSet());
            Set<String> refs = content.blocks().stream().filter(b -> b.children() != null).flatMap(b -> b.children().stream())
                    .filter(DocumentFieldRef.class::isInstance).map(r -> ((DocumentFieldRef) r).field())
                    .collect(Collectors.toSet());
            assertThat(refs).isEqualTo(names);
        }
    }

    private static SavedComponent component(UUID workspaceId, boolean global, String name) {
        SavedComponent c = new SavedComponent();
        c.setId(UUID.randomUUID());
        c.setWorkspaceId(workspaceId);
        c.setGlobal(global);
        c.setName(name);
        c.setContent(new DocumentContent(List.of()));
        c.setFields(List.of());
        c.setCreatedAt(Instant.now());
        return c;
    }
}
