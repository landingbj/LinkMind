package ai.common.exception.translator;

import ai.common.exception.ApiError;
import ai.common.exception.code.CommonErrorCode;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

public class CompositeExceptionTranslator implements ExceptionTranslator{
    private final List<ExceptionTranslator> translators;

    public CompositeExceptionTranslator(List<ExceptionTranslator> translators) {
        List<ExceptionTranslator> sorted = new ArrayList<ExceptionTranslator>(translators);
        Collections.sort(sorted, new Comparator<ExceptionTranslator>() {
            @Override
            public int compare(ExceptionTranslator a, ExceptionTranslator b) {
                return Integer.compare(a.order(), b.order());
            }
        });
        this.translators = Collections.unmodifiableList(sorted);
    }

    /** Creates the default LinkMind translator chain covering all known core/SDK exceptions. */
    public static CompositeExceptionTranslator defaultChain() {
        return new CompositeExceptionTranslator(Arrays.<ExceptionTranslator>asList(
                new LinkMindExceptionTranslator(),
                new DashScopeExceptionTranslator(),
                new QianfanExceptionTranslator(),
                new InputParseExceptionTranslator(),
                new StorageExceptionTranslator(),
                new FallbackExceptionTranslator()
        ));
    }
    @Override
    public int order() {
        return 0;
    }

    @Override
    public boolean supports(Throwable ex) {
        return ex != null;
    }

    @Override
    public ApiError translate(Throwable ex, String requestId) {
        Throwable target = unwrap(ex);
        if (target == null) {
            return ApiError.from(CommonErrorCode.INTERNAL_ERROR, null, requestId);
        }
        // First pass: match unwrapped exception
        for (ExceptionTranslator translator : translators) {
            if (translator.supports(target)) {
                return translator.translate(target, requestId);
            }
        }
        // Second pass: walk cause chain for wrapped SDK exceptions (e.g. new RuntimeException(apiEx))
        Throwable cause = target.getCause();
        int depth = 0;
        while (cause != null && cause != target && depth < 5) {
            for (ExceptionTranslator translator : translators) {
                if (translator.order() < Integer.MAX_VALUE && translator.supports(cause)) {
                    return translator.translate(cause, requestId);
                }
            }
            cause = cause.getCause();
            depth++;
        }
        return ApiError.from(CommonErrorCode.INTERNAL_ERROR, null, requestId);
    }

    private Throwable unwrap(Throwable ex) {
        Throwable current = ex;
        int depth = 0;
        while (current != null && depth < 5) {
            if (current instanceof InvocationTargetException && ((InvocationTargetException) current).getTargetException() != null) {
                current = ((InvocationTargetException) current).getTargetException();
            } else if ((current instanceof CompletionException || current instanceof ExecutionException)
                    && current.getCause() != null) {
                current = current.getCause();
            } else if (current.getClass() == RuntimeException.class && current.getCause() != null) {
                current = current.getCause();
            } else {
                break;
            }
            depth++;
        }
        return current;
    }
}
