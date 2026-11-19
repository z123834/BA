package com.ba.shop.controller;

import com.ba.common.annotation.RequireIdentity;
import com.ba.common.enums.AccessKind;
import com.ba.common.utils.Result;
import com.ba.shop.service.IAiAnalysisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "AI经营分析")
@RestController
@RequestMapping("/shop-ai")
@RequiredArgsConstructor
public class AiAnalysisController {

    private final IAiAnalysisService aiAnalysisService;

    @Data
    public static class ReportForm {
        /** 统计天数，默认 30 */
        private Integer days = 30;
    }

    @Data
    public static class AskForm {
        /** 必填 */
        private String question;
        /** 统计天数，默认 30 */
        private Integer days = 30;
        /** 最近若干轮对话，每项 [role, content]，role ∈ user|assistant；可空 */
        private List<String[]> history;
    }

    @Operation(summary = "生成经营分析报告",
            description = "基于本店近 N 天订单数据由大模型产出建议；同步接口，响应可能十几秒，前端要做 loading")
    @PostMapping("report")
    @RequireIdentity(AccessKind.USER_ONLY)
    public Result<String> report(@RequestBody(required = false) ReportForm form) {
        int days = form == null || form.getDays() == null ? 30 : form.getDays();
        return Result.success(aiAnalysisService.report(days));
    }

    @Operation(summary = "就本店数据追问",
            description = "多轮上下文由前端回传 history（服务端不存会话）；每次都会重取最新数据再回答")
    @PostMapping("ask")
    @RequireIdentity(AccessKind.USER_ONLY)
    public Result<String> ask(@RequestBody AskForm form) {
        int days = form.getDays() == null ? 30 : form.getDays();
        return Result.success(aiAnalysisService.ask(form.getQuestion(), form.getHistory(), days));
    }
}
