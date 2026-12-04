package io.github.kern0x1b.ideaformat.services.editor;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.EditorFactory;
import com.intellij.openapi.editor.EditorKind;
import com.intellij.openapi.editor.event.EditorEventMulticaster;
import com.intellij.openapi.editor.event.EditorFactoryListener;
import com.intellij.openapi.fileTypes.FileType;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.stream.Stream;

/**
 * Headless formatting never opens an editor. The formatter only asks which editors show a document (to move
 * carets after large rewrites), and the answer is none; everything that would create an editor is unsupported.
 */
public class NoEditorFactory extends EditorFactory {

    private static final String NO_EDITORS = "Editors are not available in standalone formatting";

    @Override
    public @NotNull Stream<Editor> editors(@NotNull Document document, Project project) {
        return Stream.empty();
    }

    @Override
    public Editor @NotNull [] getAllEditors() {
        return new Editor[0];
    }

    @Override
    public @NotNull List<Editor> getEditorList() {
        return List.of();
    }

    @Override
    public void addEditorFactoryListener(@NotNull EditorFactoryListener listener) {
    }

    @Override
    public void addEditorFactoryListener(@NotNull EditorFactoryListener listener, @NotNull Disposable parentDisposable) {
    }

    @Override
    public void removeEditorFactoryListener(@NotNull EditorFactoryListener listener) {
    }

    @Override
    public @NotNull Document createDocument(@NotNull CharSequence text) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull Document createDocument(char @NotNull [] text) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull Document createDocument(boolean allowUpdatesWithoutWriteAction) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull Document createDocument(@NotNull CharSequence text, boolean acceptsSlashR, boolean allowUpdatesWithoutWriteAction) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull Editor createEditor(@NotNull Document document) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull Editor createViewer(@NotNull Document document) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull Editor createEditor(@NotNull Document document, Project project) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull Editor createEditor(@NotNull Document document, Project project, @NotNull EditorKind kind) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull Editor createEditor(@NotNull Document document, Project project, @NotNull FileType fileType, boolean isViewer) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull Editor createEditor(@NotNull Document document, Project project, @NotNull VirtualFile file, boolean isViewer) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull Editor createEditor(@NotNull Document document, Project project, @NotNull VirtualFile file, boolean isViewer, @NotNull EditorKind kind) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull Editor createViewer(@NotNull Document document, Project project) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull Editor createViewer(@NotNull Document document, Project project, @NotNull EditorKind kind) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public void releaseEditor(@NotNull Editor editor) {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public @NotNull EditorEventMulticaster getEventMulticaster() {
        throw new UnsupportedOperationException(NO_EDITORS);
    }

    @Override
    public void refreshAllEditors() {
        throw new UnsupportedOperationException(NO_EDITORS);
    }
}
