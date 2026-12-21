package io.throughline.persistence.artifact;

/**
 * 产物修订版本重复（同一产物同一版本已存在）。
 */
public class DuplicateArtifactRevisionException extends RuntimeException {

    public DuplicateArtifactRevisionException(String message) {
        super(message);
    }
}