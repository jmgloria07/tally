package app.tally.weighin;

import app.tally.common.ClockConfig;
import app.tally.common.NotFoundException;
import app.tally.common.PageResponse;
import java.time.Clock;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WeighInService {

    private final WeighInRepository repository;
    private final Clock clock;

    public WeighInService(WeighInRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<WeighInDto.Response> page(Pageable pageable) {
        return PageResponse.of(repository.findPageByOrderByWeighDateDescIdDesc(pageable), WeighInDto.Response::from);
    }

    @Transactional
    public WeighInDto.Response create(WeighInDto.Request request) {
        WeighIn weighIn = new WeighIn(ClockConfig.now(clock));
        request.applyTo(weighIn);
        return WeighInDto.Response.from(repository.save(weighIn));
    }

    @Transactional
    public WeighInDto.Response update(long id, WeighInDto.Request request) {
        WeighIn weighIn = repository.findById(id).orElseThrow(() -> new NotFoundException("Weigh-in not found"));
        request.applyTo(weighIn);
        return WeighInDto.Response.from(weighIn);
    }

    @Transactional
    public void delete(long id) {
        WeighIn weighIn = repository.findById(id).orElseThrow(() -> new NotFoundException("Weigh-in not found"));
        repository.delete(weighIn);
    }
}
