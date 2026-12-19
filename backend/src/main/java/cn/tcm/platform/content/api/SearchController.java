package cn.tcm.platform.content.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.content.application.SearchService;
import org.springframework.web.bind.annotation.*;

@RestController
public class SearchController {
    private final SearchService search;

    public SearchController(SearchService search) { this.search = search; }

    @GetMapping("/api/v1/search")
    public ApiResponse<SearchService.Results> search(@RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "ALL") String type, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int pageSize) {
        return ApiResponse.ok(search.search(q, type, page, pageSize));
    }
}
