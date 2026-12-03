package com.e2d.odin.application.document;

/**
 * Si el lector OCR respondió en la última comprobación del carril del lector. En memoria: tras arrancar no se sabe y
 * no se avisa. No se pregunta al lector desde la petición del panel porque no contesta mientras lee.
 */
public class ReaderAvailability {

    private enum State { UNKNOWN, RESPONDING, NOT_RESPONDING }

    // lo escribe el carril del lector y lo leen las peticiones
    private volatile State state = State.UNKNOWN;

    public void record(boolean responding) {
        state = responding ? State.RESPONDING : State.NOT_RESPONDING;
    }

    public boolean notResponding() {
        return state == State.NOT_RESPONDING;
    }
}
