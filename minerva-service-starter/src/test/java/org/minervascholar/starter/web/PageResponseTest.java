package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class PageResponseTest {

    private static final int PAGE_NUMBER = 1;
    private static final int PAGE_SIZE = 2;
    private static final long TOTAL_ELEMENTS = 5L;
    private static final int EXPECTED_TOTAL_PAGES = 3;
    private static final String FIRST_ITEM = "alice";
    private static final String SECOND_ITEM = "bob";

    @Test
    void convertsSpringDataPageDirectly() {
        Page<String> springPage = new PageImpl<>(
                List.of(FIRST_ITEM, SECOND_ITEM),
                PageRequest.of(PAGE_NUMBER, PAGE_SIZE),
                TOTAL_ELEMENTS
        );

        PageResponse<String> response = PageResponse.from(springPage);

        assertThat(response.content()).containsExactly(FIRST_ITEM, SECOND_ITEM);
        assertThat(response.page()).isEqualTo(PAGE_NUMBER);
        assertThat(response.size()).isEqualTo(PAGE_SIZE);
        assertThat(response.totalElements()).isEqualTo(TOTAL_ELEMENTS);
        assertThat(response.totalPages()).isEqualTo(EXPECTED_TOTAL_PAGES);
    }

    @Test
    void convertsSpringDataPageWithMapper() {
        Page<String> springPage = new PageImpl<>(
                List.of(FIRST_ITEM, SECOND_ITEM),
                PageRequest.of(PAGE_NUMBER, PAGE_SIZE),
                TOTAL_ELEMENTS
        );

        PageResponse<Integer> response = PageResponse.from(springPage, String::length);

        assertThat(response.content()).containsExactly(FIRST_ITEM.length(), SECOND_ITEM.length());
        assertThat(response.page()).isEqualTo(PAGE_NUMBER);
        assertThat(response.size()).isEqualTo(PAGE_SIZE);
        assertThat(response.totalElements()).isEqualTo(TOTAL_ELEMENTS);
        assertThat(response.totalPages()).isEqualTo(EXPECTED_TOTAL_PAGES);
    }
}
