package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.shared.adapter.in.web.ProblemItem;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.multipart.support.StandardMultipartHttpServletRequest;
import org.springframework.web.util.WebUtils;

/**
 * Checks an upload's parts against the contract's {@code OrderImportUpload}, which holds one
 * {@code file} and nothing else ({@code additionalProperties: false}). Spring binds the first part
 * named {@code file} and drops the rest without a word, so a dispatcher who picked two files would
 * plan a day without the second (#460 review G1).
 *
 * <p>Files are read from Spring's multipart view and fields from the servlet's parts: a test's
 * {@code MockMvc} puts a file it is given only in the first, and Tomcat puts every part in the
 * second, so neither is counted twice.
 */
final class UploadParts {

    /** The contract's one part. */
    static final String FILE = "file";

    /** The contract's item code for a part the upload doesn't declare, as for a body's property. */
    static final String UNKNOWN_PART = "UNKNOWN_PROPERTY";

    /** The contract's item code for a part sent twice, as for a body's repeated key. */
    static final String REPEATED_PART = "DUPLICATE_PROPERTY";

    private UploadParts() {}

    /**
     * The first part beyond the one {@code file}, as an item at its name's pointer.
     *
     * @param request the upload, a multipart request Spring has already parsed
     * @return the item, or empty when the upload holds exactly one {@code file}
     * @throws UncheckedIOException when the parts the container parsed can't be read, a server fault
     * @throws IllegalStateException when the request is not the multipart one Spring parsed
     */
    static Optional<ProblemItem> extraPart(HttpServletRequest request) {
        for (Map.Entry<String, List<MultipartFile>> files :
                multipartOf(request).getMultiFileMap().entrySet()) {
            if (!FILE.equals(files.getKey())) {
                return Optional.of(buildProblemItem(UNKNOWN_PART, files.getKey()));
            }
            if (files.getValue().size() > 1) {
                return Optional.of(buildProblemItem(REPEATED_PART, FILE));
            }
        }
        for (Part part : partsOf(request)) {
            if (part.getSubmittedFileName() == null) {
                return Optional.of(
                        buildProblemItem(FILE.equals(part.getName()) ? REPEATED_PART : UNKNOWN_PART, part.getName()));
            }
        }
        return Optional.empty();
    }

    private static MultipartHttpServletRequest multipartOf(HttpServletRequest request) {
        MultipartHttpServletRequest multipart = WebUtils.getNativeRequest(request, MultipartHttpServletRequest.class);
        return multipart != null ? multipart : new StandardMultipartHttpServletRequest(request);
    }

    private static Iterable<Part> partsOf(HttpServletRequest request) {
        try {
            return request.getParts();
        } catch (IOException unreadable) {
            // Spring parsed these parts to bind the file, so the container holds them already.
            throw new UncheckedIOException("the upload's parts could not be read", unreadable);
        } catch (ServletException unparsed) {
            throw new IllegalStateException("the upload's parts could not be read", unparsed);
        }
    }

    /** An item at the part's name, escaped as a JSON pointer's token (RFC 6901). */
    private static ProblemItem buildProblemItem(String code, String name) {
        return ProblemItem.atPointer(code, "/" + name.replace("~", "~0").replace("/", "~1"));
    }
}
