package cl.paolicias.auth.controller;

import cl.paolicias.auth.dto.LoginRequest;
import cl.paolicias.auth.dto.LoginResponse;
import cl.paolicias.auth.dto.RegistroRequest;
import cl.paolicias.auth.dto.UsuarioResponse;
import cl.paolicias.auth.services.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public LoginResponse login(@RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/registro")
    @ResponseStatus(HttpStatus.CREATED)
    public LoginResponse registro(@RequestBody RegistroRequest request) {
        return authService.registrar(request);
    }

    // Protegido por AdminInterceptor: requiere Bearer token de un ADMIN
    @PostMapping("/registro/staff")
    @ResponseStatus(HttpStatus.CREATED)
    public UsuarioResponse registroStaff(@RequestBody RegistroRequest request) {
        return authService.registrarStaff(request);
    }

    @GetMapping("/salud")
    public String salud() {
        return "auth-service OK";
    }
}