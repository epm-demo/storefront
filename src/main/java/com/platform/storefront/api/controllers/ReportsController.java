package com.platform.storefront.api.controllers;

import com.platform.storefront.api.ReportsApi;
import com.platform.storefront.dto.ReportReferenceDto;
import com.platform.storefront.dto.ReportRequestDto;
import com.platform.storefront.service.report.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class ReportsController implements ReportsApi {

    private final ReportService reportService;

    @Override
    public ResponseEntity<ReportReferenceDto> requestReport(ReportRequestDto reportRequestDto) {
        return ResponseEntity.accepted().body(new ReportReferenceDto(reportService.request(reportRequestDto)));
    }
}
