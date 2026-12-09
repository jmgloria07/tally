package app.tally.workout;

import app.tally.common.Checks;
import app.tally.common.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/workouts")
public class WorkoutController {

    private final WorkoutService workoutService;

    public WorkoutController(WorkoutService workoutService) {
        this.workoutService = workoutService;
    }

    /** One page, newest first, with the total (see P1, P2). */
    @GetMapping
    public PageResponse<WorkoutDto.Response> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return workoutService.page(Checks.pageRequest(page, size));
    }

    /** {@code 201} for a new workout, {@code 200} when the submissionId was already saved. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<WorkoutDto.Response> create(@RequestBody WorkoutDto.Request request) {
        WorkoutService.CreateResult result = workoutService.create(request);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.workout());
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public WorkoutDto.Response replace(@PathVariable long id, @RequestBody WorkoutDto.Request request) {
        return workoutService.replace(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        workoutService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
