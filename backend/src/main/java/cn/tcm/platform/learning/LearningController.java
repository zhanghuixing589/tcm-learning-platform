package cn.tcm.platform.learning;

import cn.tcm.platform.common.ApiResponse;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController
@RequestMapping("/api/v1/learning")
public class LearningController {
    private final QuestionBank bank;
    private final ReadingQuiz quiz;
    LearningController(QuestionBank bank,ReadingQuiz quiz){this.bank=bank;this.quiz=quiz;}
    private long actor(Principal p){return Long.parseLong(p.getName());}

    @PostMapping("/questions")
    public ApiResponse<?> create(Principal p,@RequestBody QuestionBank.Input input){
        return ApiResponse.ok(bank.submit(actor(p),input));
    }
    @GetMapping("/questions")
    public ApiResponse<?> questions(Principal p,@RequestParam String queue,@RequestParam(defaultValue="1") int page){
        return ApiResponse.ok(bank.list(actor(p),queue,page));
    }
    @PostMapping("/questions/{id}/decision")
    public ApiResponse<?> decide(Principal p,@PathVariable long id,@RequestBody QuestionBank.Decision input){
        bank.decide(actor(p),id,input);
        return ApiResponse.ok(null);
    }
    @GetMapping("/available/{revision}")
    public ApiResponse<?> available(@PathVariable long revision){return ApiResponse.ok(quiz.available(revision));}
    @PostMapping("/attempts")
    public ApiResponse<?> start(Principal p,@RequestBody ReadingQuiz.Start input){return ApiResponse.ok(quiz.start(actor(p),input));}
    @GetMapping("/attempts/{id}")
    public ApiResponse<?> view(Principal p,@PathVariable long id){return ApiResponse.ok(quiz.view(actor(p),id));}
    @PostMapping("/attempts/{id}/submit")
    public ApiResponse<?> submit(Principal p,@PathVariable long id,@RequestBody ReadingQuiz.Answers input){
        return ApiResponse.ok(quiz.submit(actor(p),id,input));
    }
    @GetMapping("/history")
    public ApiResponse<?> history(Principal p,@RequestParam(defaultValue="1") int page){return ApiResponse.ok(quiz.history(actor(p),page));}
}
