package net.mcft.copy.backpacks.misc;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;

/** Number of columns and rows of a backpack's inventory. */
public class BackpackSize {

	private static final Pattern PATTERN = Pattern.compile("^\\[([1-9]\\d?)x([1-9])\\]$");

	public static final BackpackSize MIN = new BackpackSize(1, 1);
	public static final BackpackSize MAX = new BackpackSize(17, 6);

	private final int _columns;
	private final int _rows;

	public int getColumns() { return _columns; }
	public int getRows() { return _rows; }

	public BackpackSize(int columns, int rows) {
		_columns = columns;
		_rows    = rows;
	}

	/** Parses a size written like "[9x4]". */
	public static BackpackSize parse(String str) {
		Matcher matcher = PATTERN.matcher(str);
		if (!matcher.matches()) throw new IllegalArgumentException(
			"Invalid backpack size value '" + str + "'");
		int columns = Integer.parseInt(matcher.group(1));
		int rows    = Integer.parseInt(matcher.group(2));
		if ((columns > MAX.getColumns()) || (rows > MAX.getRows())) throw new IllegalArgumentException(
			"Backpack size value " + str + " over maximum (" + BackpackSize.MAX + ")");
		return new BackpackSize(columns, rows);
	}

	/** Parses a size from NBT. Accepts a byte array, int array or list of two numbers
	 *  (custom sizes are set with the item tag backpack:{size:[columns,rows]}).
	 *  Throws IllegalArgumentException if the tag isn't one of those. */
	public static BackpackSize parse(Tag tag) {
		BackpackSize size = tryParse(tag);
		if (size == null) throw new IllegalArgumentException("Invalid backpack size tag " + tag);
		return size;
	}

	/** Like parse(Tag), but returns null instead of throwing for a tag that isn't
	 *  two numbers (edited NBT: an array or list that's too short, or holds non-numbers). */
	public static BackpackSize tryParse(Tag tag) {
		int columns, rows;
		if ((tag instanceof ByteArrayTag array) && (array.size() >= 2)) {
			columns = array.getAsByteArray()[0];
			rows    = array.getAsByteArray()[1];
		} else if ((tag instanceof IntArrayTag array) && (array.size() >= 2)) {
			columns = array.getAsIntArray()[0];
			rows    = array.getAsIntArray()[1];
		} else if ((tag instanceof ListTag list) && (list.size() >= 2)
		           && (list.get(0) instanceof NumericTag first) && (list.get(1) instanceof NumericTag second)) {
			columns = first.getAsInt();
			rows    = second.getAsInt();
		} else return null;
		// Keep the size within what the backpack screen can show.
		columns = Math.max(MIN.getColumns(), Math.min(MAX.getColumns(), columns));
		rows    = Math.max(MIN.getRows(), Math.min(MAX.getRows(), rows));
		return new BackpackSize(columns, rows);
	}

	/** Saves the size as a byte array [columns, rows], the same format the 1.12.2 mod used. */
	public ByteArrayTag serializeNBT() {
		return new ByteArrayTag(new byte[]{ (byte)_columns, (byte)_rows });
	}


	@Override
	public boolean equals(Object obj) {
		if (!(obj instanceof BackpackSize size)) return false;
		return (size._columns == _columns) && (size._rows == _rows);
	}

	@Override
	public int hashCode() { return _columns * 31 + _rows; }

	@Override
	public String toString() { return "[" + _columns + "x" + _rows + "]"; }

}
