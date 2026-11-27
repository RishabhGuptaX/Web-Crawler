package com.crawler.util;
import org.junit.jupiter.api.Test;import java.net.URI;import static org.junit.jupiter.api.Assertions.*;
class PublicAddressValidatorTest {@Test void localHostBlocked(){assertThrows(Exception.class,()->PublicAddressValidator.validatePublic(URI.create("http://127.0.0.1/"),false));}@Test void localTestOverrideIsExplicit(){assertDoesNotThrow(()->PublicAddressValidator.validatePublic(URI.create("http://127.0.0.1/"),true));}}
