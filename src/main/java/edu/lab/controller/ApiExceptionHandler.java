package edu.lab.controller;
import edu.lab.service.ChatFailure;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    ResponseEntity<ErrorResponse> uploadTooLarge(Exception e) {
        return ResponseEntity.status(413).body(new ErrorResponse("PDF_TOO_LARGE", "La carga supera el límite multipart"));
    }
    @ExceptionHandler(org.springframework.web.multipart.MultipartException.class)
    ResponseEntity<ErrorResponse> multipartInvalid(Exception e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("INVALID_MULTIPART", "Carga multipart inválida"));
    }
    public record ErrorResponse(String code, String message) {}
    @ExceptionHandler(ChatFailure.class)
    ResponseEntity<ErrorResponse> failure(ChatFailure e) {
        return ResponseEntity.status(e.status()).body(new ErrorResponse(e.code(), e.getMessage()));
    }
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
        org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<ErrorResponse> invalid(Exception e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("INVALID_REQUEST", "JSON inválido: revise los campos permitidos, el modo y el mensaje de texto no vacío"));
    }
    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception e) {
        if (e instanceof org.springframework.web.ErrorResponse error)
            return ResponseEntity.status(error.getStatusCode()).body(new ErrorResponse("HTTP_ERROR", "Solicitud HTTP no admitida"));
        return ResponseEntity.internalServerError().body(new ErrorResponse("INTERNAL_ERROR", "Error interno del laboratorio"));
    }
}
