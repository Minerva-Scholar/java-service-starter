package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(PageQueryTest.ListingController.class)
@Import(PageQueryTest.ListingController.class)
class PageQueryTest {

    private static final String LIST_ENDPOINT = "/items";
    private static final String PAGE_PARAM = "page";
    private static final String SIZE_PARAM = "size";
    private static final String TYPE_VALIDATION_ERROR = "validation-error";
    private static final String SORT_PROPERTY = "id";
    private static final int REQUESTED_PAGE = 3;
    private static final int REQUESTED_SIZE = 50;
    private static final int NEGATIVE_PAGE = -1;
    private static final int ZERO_SIZE = 0;
    private static final int OVERSIZED = PageQuery.MAX_SIZE + 1;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void appliesDefaultsWhenParametersAreMissing() throws Exception {
        mockMvc.perform(get(LIST_ENDPOINT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(PageQuery.DEFAULT_PAGE))
                .andExpect(jsonPath("$.size").value(PageQuery.DEFAULT_SIZE));
    }

    @Test
    void bindsRequestedPageAndSize() throws Exception {
        mockMvc.perform(get(LIST_ENDPOINT)
                        .param(PAGE_PARAM, String.valueOf(REQUESTED_PAGE))
                        .param(SIZE_PARAM, String.valueOf(REQUESTED_SIZE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(REQUESTED_PAGE))
                .andExpect(jsonPath("$.size").value(REQUESTED_SIZE));
    }

    @Test
    void rejectsNegativePage() throws Exception {
        mockMvc.perform(get(LIST_ENDPOINT).param(PAGE_PARAM, String.valueOf(NEGATIVE_PAGE)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_VALIDATION_ERROR))
                .andExpect(jsonPath("$.errors.page").exists());
    }

    @Test
    void rejectsSizeOutsideBounds() throws Exception {
        mockMvc.perform(get(LIST_ENDPOINT).param(SIZE_PARAM, String.valueOf(ZERO_SIZE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.size").exists());

        mockMvc.perform(get(LIST_ENDPOINT).param(SIZE_PARAM, String.valueOf(OVERSIZED)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.size").exists());
    }

    @Test
    void convertsToPageableWithSort() {
        Sort sort = Sort.by(SORT_PROPERTY);

        Pageable pageable = new PageQuery(REQUESTED_PAGE, REQUESTED_SIZE).toPageable(sort);

        assertThat(pageable.getPageNumber()).isEqualTo(REQUESTED_PAGE);
        assertThat(pageable.getPageSize()).isEqualTo(REQUESTED_SIZE);
        assertThat(pageable.getSort()).isEqualTo(sort);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }

    @RestController
    static class ListingController {

        @GetMapping(LIST_ENDPOINT)
        PageQuery list(@Valid PageQuery pageQuery) {
            return pageQuery;
        }
    }
}
