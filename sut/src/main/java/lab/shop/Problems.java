package lab.shop;

/** Business failures the API maps to HTTP statuses (see {@link ApiErrors}). */
final class Problems {

    private Problems() {
    }
}

class NotFoundException extends RuntimeException {
    NotFoundException(String message) {
        super(message);
    }
}

class OutOfStockException extends RuntimeException {
    OutOfStockException(long productId) {
        super("product " + productId + " is out of stock");
    }
}

class InvalidOrderException extends RuntimeException {
    InvalidOrderException(String message) {
        super(message);
    }
}

class PaymentFailedException extends RuntimeException {
    PaymentFailedException(String message) {
        super(message);
    }
}
