package shim.java.awt;

/** java.awt.Container. The game component is one; nothing is ever added to it. */
public class Container extends Component {

	public Component add(Component c) {
		return c;
	}

	public void remove(Component c) {
	}

	public void setLayout(Object layout) {
	}
}
