package io.github.kern0x1b.ideaformat.services.psi;

import com.intellij.codeInsight.ExternalAnnotationsManager;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiAnnotation;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiModifierListOwner;
import com.intellij.psi.PsiNameValuePair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Formatting never consults external annotations, so this manager reports that none exist
 * and refuses every modification.
 */
public class NoExternalAnnotationsManager extends ExternalAnnotationsManager {

    @Override
    public boolean hasAnnotationRootsForFile(@NotNull VirtualFile file) {
        return false;
    }

    @Override
    public @Nullable PsiAnnotation findExternalAnnotation(@NotNull PsiModifierListOwner listOwner, @NotNull String annotationFQN) {
        return null;
    }

    @Override
    public @Nullable List<PsiAnnotation> findExternalAnnotations(@NotNull PsiModifierListOwner listOwner, @NotNull String annotationFQN) {
        return null;
    }

    @Override
    public boolean isExternalAnnotationWritable(@NotNull PsiModifierListOwner listOwner, @NotNull String annotationFQN) {
        return false;
    }

    @Override
    public PsiAnnotation @Nullable [] findExternalAnnotations(@NotNull PsiModifierListOwner listOwner) {
        return null;
    }

    @Override
    public @Nullable List<PsiAnnotation> findDefaultConstructorExternalAnnotations(@NotNull PsiClass aClass) {
        return null;
    }

    @Override
    public @Nullable List<PsiAnnotation> findDefaultConstructorExternalAnnotations(@NotNull PsiClass aClass, @NotNull String annotationFQN) {
        return null;
    }

    @Override
    public void annotateExternally(@NotNull PsiModifierListOwner listOwner, @NotNull String annotationFQName,
                                   @NotNull PsiFile fromFile, PsiNameValuePair @Nullable [] value) {
        throw new UnsupportedOperationException("External annotations are not supported");
    }

    @Override
    public boolean deannotate(@NotNull PsiModifierListOwner listOwner, @NotNull String annotationFQN) {
        throw new UnsupportedOperationException("External annotations are not supported");
    }

    @Override
    public boolean editExternalAnnotation(@NotNull PsiModifierListOwner listOwner, @NotNull String annotationFQN,
                                          PsiNameValuePair @Nullable [] value) {
        throw new UnsupportedOperationException("External annotations are not supported");
    }

    @Override
    public @NotNull AnnotationPlace chooseAnnotationsPlaceNoUi(@NotNull PsiElement element) {
        return AnnotationPlace.NOWHERE;
    }

    @Override
    public @NotNull AnnotationPlace chooseAnnotationsPlace(@NotNull PsiElement element) {
        return AnnotationPlace.NOWHERE;
    }

    @Override
    public @Nullable List<PsiFile> findExternalAnnotationsFiles(@NotNull PsiModifierListOwner listOwner) {
        return null;
    }

    @Override
    public boolean hasConfiguredAnnotationRoot(@NotNull PsiModifierListOwner owner) {
        return false;
    }
}
