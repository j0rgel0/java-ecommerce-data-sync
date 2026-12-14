package dev.orderflow;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:sync_api;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password="
})
@AutoConfigureMockMvc
class SyncApiTest {
    private static final String ROW = "ORD,1,BAG,2,5.00,1.20,0.10,USD,2026-06-07";
    @Autowired MockMvc http;
    @MockitoBean MarketplaceClient client;

    @Test void aThrottleAndOverlappingPagesStillGiveOneSale() throws Exception {
        when(client.get("DEMO","",1)).thenReturn(new MarketplaceClient.Page(List.of(ROW),"two"));
        when(client.get("DEMO","two",1)).thenThrow(new MarketplaceClient.UpstreamFailure(429));
        when(client.get("DEMO","two",2)).thenReturn(new MarketplaceClient.Page(List.of(ROW),null));
        http.perform(post("/api/sellers/DEMO/sync")).andExpect(status().isCreated())
            .andExpect(jsonPath("$.pages").value(2)).andExpect(jsonPath("$.retries").value(1))
            .andExpect(jsonPath("$.inserted").value(1)).andExpect(jsonPath("$.duplicates").value(1));
        http.perform(get("/api/sellers/DEMO/report")).andExpect(jsonPath("$.profitCents").value(750));
    }

    @Test void exhaustedRetriesDiscardTheEntireSnapshot() throws Exception {
        when(client.get("DOWN","",1)).thenReturn(new MarketplaceClient.Page(List.of(ROW),"two"));
        for (int i=1; i<=3; i++) {
            when(client.get("DOWN","two",i)).thenThrow(new MarketplaceClient.UpstreamFailure(503));
        }
        http.perform(post("/api/sellers/DOWN/sync")).andExpect(status().isBadGateway());
        http.perform(get("/api/sellers/DOWN/report")).andExpect(jsonPath("$.units").value(0));
    }

    @Test void cyclicCursorsCannotKeepASyncRunning() throws Exception {
        var cycle = new MarketplaceClient.Page(List.of(ROW),"same");
        when(client.get("CYCLE","",1)).thenReturn(cycle);
        when(client.get("CYCLE","same",1)).thenReturn(cycle);
        http.perform(post("/api/sellers/CYCLE/sync")).andExpect(status().isBadGateway());
        http.perform(get("/api/sellers/CYCLE/report")).andExpect(jsonPath("$.units").value(0));
    }

    @Test void upstreamCannotSmuggleAnExtraLine() throws Exception {
        when(client.get("BROKEN","",1)).thenReturn(new MarketplaceClient.Page(List.of(ROW+"\n"+ROW),null));
        http.perform(post("/api/sellers/BROKEN/sync")).andExpect(status().isBadGateway());
        http.perform(get("/api/sellers/BROKEN/report")).andExpect(jsonPath("$.units").value(0));
    }
}
