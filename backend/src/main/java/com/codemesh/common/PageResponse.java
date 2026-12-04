package com.codemesh.common;
import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.*;
import com.codemesh.common.error.ApiException;
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    public static Pageable request(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE)
            throw ApiException.badRequest("page must be nonnegative and size between 1 and 100");
        return PageRequest.of(page, size);
    }
    public static <E,T> PageResponse<T> from(Page<E> page, Function<E,T> map) {
        return new PageResponse<>(page.getContent().stream().map(map).toList(), page.getNumber(),
            page.getSize(), page.getTotalElements(), page.getTotalPages());
    }
}
