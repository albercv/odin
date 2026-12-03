package com.e2d.odin.application.document;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Si el lector OCR rechaza el secreto de la instalación ({@code ODIN_READER_TOKEN}): es un fallo de configuración, no
 * del documento, y lo tiene que ver el administrador. En memoria: lo escribe el cliente del lector y lo lee el panel;
 * tras arrancar no se sabe hasta la primera comprobación del carril del lector.
 */
public class ReaderTokenStatus {

    private final AtomicBoolean rejected = new AtomicBoolean();

    public boolean rejected() {
        return rejected.get();
    }

    /** Devuelve si ha cambiado, para registrar solo el cambio y no cada comprobación. */
    public boolean update(boolean nowRejected) {
        return rejected.getAndSet(nowRejected) != nowRejected;
    }
}
