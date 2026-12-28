package kr.edu.common;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

@ControllerAdvice
class ErrorViews {
    @ExceptionHandler(ResponseStatusException.class)
    ModelAndView rejected(ResponseStatusException failure) {
        String message = failure.getReason() == null ? "요청을 처리할 수 없습니다." : failure.getReason();
        var view = new ModelAndView("error");
        view.setStatus(failure.getStatusCode());
        view.addObject("feedback", message);
        return view;
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ModelAndView conflict() {
        return message(HttpStatus.CONFLICT, "이미 등록된 정보이거나 연결된 기록이 있습니다. 입력과 연결 내역을 확인해 주세요.");
    }

    private ModelAndView message(HttpStatus status, String text) {
        var view = new ModelAndView("error");
        view.setStatus(status);
        view.addObject("feedback", text);
        return view;
    }
}
