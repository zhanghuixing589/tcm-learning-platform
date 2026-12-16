package cn.tcm.platform.qa.infrastructure;

import cn.tcm.platform.qa.application.IndexJobs;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;

/** Application and live task identity are checked before reading a single body byte. */
public final class IndexInternalAuthenticationFilter extends OncePerRequestFilter {
    public static final Pattern PATH=Pattern.compile("/internal/v1/index-jobs/([1-9][0-9]{0,18})/validate");
    private final byte[] secret;private final IndexJobs jobs;
    public IndexInternalAuthenticationFilter(String token,IndexJobs jobs){this.secret=token.getBytes(StandardCharsets.UTF_8);this.jobs=jobs;}
    @Override protected boolean shouldNotFilter(HttpServletRequest request){return !PATH.matcher(request.getRequestURI()).matches();}
    private void reject(HttpServletResponse response,int status)throws IOException{response.setStatus(status);response.setContentType("application/json");response.setHeader("Cache-Control","no-store");response.getWriter().write("{\"code\":\"INDEX_REQUEST_REJECTED\",\"message\":\"Index request rejected\",\"data\":null}");}
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws IOException,ServletException{
        if(!"POST".equals(request.getMethod())){reject(response,404);return;}
        String supplied=request.getHeader("X-Internal-Token");
        if(secret.length<32||supplied==null||supplied.length()>4096||!MessageDigest.isEqual(secret,supplied.getBytes(StandardCharsets.UTF_8))){reject(response,401);return;}
        var match=PATH.matcher(request.getRequestURI());match.matches();long job;
        try{job=Long.parseLong(match.group(1));}catch(NumberFormatException e){reject(response,404);return;}
        if(!jobs.live(job,request.getHeader("X-Job-Run-Token"))&&!jobs.inspecting(job,request.getHeader("X-Job-Run-Token"))){reject(response,404);return;}
        byte[] body=request.getInputStream().readNBytes(16385);
        if(body.length>16384){reject(response,400);return;}
        response.setHeader("Cache-Control","no-store");
        chain.doFilter(new HttpServletRequestWrapper(request){
            @Override public ServletInputStream getInputStream(){var input=new ByteArrayInputStream(body);return new ServletInputStream(){public int read(){return input.read();}public boolean isFinished(){return input.available()==0;}public boolean isReady(){return true;}public void setReadListener(ReadListener l){throw new UnsupportedOperationException();}};}
            @Override public BufferedReader getReader(){return new BufferedReader(new InputStreamReader(getInputStream(),StandardCharsets.UTF_8));}
        },response);
    }
}
