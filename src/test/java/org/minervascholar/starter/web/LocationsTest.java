package org.minervascholar.starter.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest({LocationsTest.BuildingController.class, LocationsTest.CampusBuildingController.class})
@Import({LocationsTest.BuildingController.class, LocationsTest.CampusBuildingController.class})
class LocationsTest {

    private static final String BUILDINGS_PATH = "/spaces/v1/buildings";
    private static final String CAMPUS_BUILDINGS_PATH = "/spaces/v1/campuses/{campusId}/buildings";
    private static final long CAMPUS_ID = 7L;
    private static final long CREATED_ID = 42L;
    private static final String EXPECTED_LOCATION = BUILDINGS_PATH + "/" + CREATED_ID;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void buildsRelativeLocationFromSameControllerGetRoute() throws Exception {
        mockMvc.perform(post(BUILDINGS_PATH))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", EXPECTED_LOCATION));
    }

    @Test
    void buildsLocationFromAnotherControllerForNestedCreation() throws Exception {
        mockMvc.perform(post(CAMPUS_BUILDINGS_PATH, CAMPUS_ID))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", EXPECTED_LOCATION));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }

    record BuildingResponse(Long id) {
    }

    @RestController
    @RequestMapping(BUILDINGS_PATH)
    public static class BuildingController {

        @PostMapping
        public ResponseEntity<BuildingResponse> create() {
            BuildingResponse created = new BuildingResponse(CREATED_ID);
            return ResponseEntity.created(Locations.of(BuildingController.class, c -> c.findById(created.id())))
                    .body(created);
        }

        @GetMapping("/{buildingId}")
        public BuildingResponse findById(@PathVariable Long buildingId) {
            return new BuildingResponse(buildingId);
        }
    }

    @RestController
    @RequestMapping(CAMPUS_BUILDINGS_PATH)
    public static class CampusBuildingController {

        @PostMapping
        public ResponseEntity<BuildingResponse> create(@PathVariable Long campusId) {
            BuildingResponse created = new BuildingResponse(CREATED_ID);
            return ResponseEntity.created(Locations.of(BuildingController.class, c -> c.findById(created.id())))
                    .body(created);
        }
    }
}
