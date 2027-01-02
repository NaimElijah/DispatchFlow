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
 * Checks that an upload holds its one {@code file} and nothing else, as the contract's {@code
 * OrderImportUpload} declares ({@code additionalProperties: false}). Spring binds the first part
 * named {@code file} and drops the rest without a word, so a dispatcher who picked two files would
 * plan a day without the second.
 *
 * <p>The check reads the files from Spring's multipart view, then the fields, which have no file
 * name, from the servlet's parts. A test's {@code MockMvc} puts a file it is given only in the
 * first, and Tomcat puts every part in the second, so the second read skips parts with a file name
 * and counts none twice.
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
     * Finds the first thing in the upload besides its one file, and returns the error that names
     * it.
     *
     * @param request the upload, a multipart request Spring has already parsed
     * @return the error, at the part's name: {@code DUPLICATE_PROPERTY} for a second {@code file},
     *     {@code UNKNOWN_PROPERTY} for any other part; empty when there is nothing besides the file
     * @throws UncheckedIOException when the parts the container parsed can't be read, a server fault
     * @throws IllegalStateException when the container can't parse the request's parts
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
