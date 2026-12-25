package io.mockk.it;

public class PackagePrivateTypes {
    public interface Parent {
    }
}

interface PackagePrivateInterface extends PackagePrivateTypes.Parent {
}

abstract class PackagePrivateAbstractClass implements PackagePrivateTypes.Parent {
}
