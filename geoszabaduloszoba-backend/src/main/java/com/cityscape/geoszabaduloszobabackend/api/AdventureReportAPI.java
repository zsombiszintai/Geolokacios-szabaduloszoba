package com.cityscape.geoszabaduloszobabackend.api;

import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureReportEntity.Category;
import com.cityscape.geoszabaduloszobabackend.service.AdventureReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/adventures/{adventureId}/reports")
public class AdventureReportAPI {
    private final AdventureReportService reports;

    public record ReportRequest(Category category, String details) {}

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void submit(@PathVariable Long adventureId, @RequestBody ReportRequest request) {
        reports.submit(adventureId, request.category(), request.details());
    }
}
