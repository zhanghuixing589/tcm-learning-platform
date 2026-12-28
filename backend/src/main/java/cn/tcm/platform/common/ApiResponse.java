package cn.tcm.platform.common;

import org.slf4j.MDC;

public record ApiResponse<T>(String code,String message,T data,String traceId) {
    // OK-成功响应
    public static <T> ApiResponse<T> ok(T data) { return new ApiResponse<>("OK","成功",data,MDC.get("traceId")); }
    // error-错误响应
    public static ApiResponse<Void> error(String code,String message) { return new ApiResponse<>(code,message,null,MDC.get("traceId")); }
}
