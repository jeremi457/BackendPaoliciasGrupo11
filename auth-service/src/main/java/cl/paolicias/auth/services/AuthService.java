package cl.paolicias.auth.services;

import cl.paolicias.auth.dto.LoginRequest;
import cl.paolicias.auth.dto.LoginResponse;
import cl.paolicias.auth.dto.RegistroRequest;
import cl.paolicias.auth.dto.UsuarioResponse;

public interface AuthService {

    LoginResponse login(LoginRequest request);

    LoginResponse registrar(RegistroRequest request);

    UsuarioResponse registrarStaff(RegistroRequest request);
}
